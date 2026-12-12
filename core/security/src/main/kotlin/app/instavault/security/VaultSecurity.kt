package app.instavault.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import app.instavault.domain.port.DefaultDispatcher
import app.instavault.domain.port.DeviceKeys
import app.instavault.domain.port.IoDispatcher
import app.instavault.domain.port.PinVault
import app.instavault.domain.port.SequenceStore
import app.instavault.domain.port.SessionRepository
import app.instavault.domain.port.SessionSnapshot
import app.instavault.domain.port.SignedBytes
import app.instavault.domain.port.SqlCipherKey
import app.instavault.domain.port.TransactionSigner
import app.instavault.model.AppError
import app.instavault.model.AuthMethod
import app.instavault.model.Outcome
import app.instavault.model.appError
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import com.google.crypto.tink.aead.AeadConfig
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class VaultBlob(
    val pinSaltB64: String = "",
    val pinHashB64: String = "",
    val pinAttempts: Int = 0,
    val lockoutUntilMs: Long = 0,
    val clientSeq: Long = 0,
    val balanceMasked: Boolean = true,
    val scramblePin: Boolean = false,
    val dynamicColor: Boolean = false,
    val autoSyncPaused: Boolean = false,
    val digitStyle: String = "FOLLOW_LOCALE",
    val forceOffline: Boolean = false,
    val injectedFailure: String = "",
    val onboarded: Boolean = false,
    val phone: String = "",
    val localOnly: Boolean = false,
    val deviceId: String = "",
    val strongBiometric: Boolean = false,
    val locked: Boolean = true,
    val dbPassphraseB64: String = "",
)

@Singleton
class VaultStore @Inject constructor(
    @ApplicationContext context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val aead: Aead
    private val dataStore: DataStore<VaultBlob>

    init {
        AeadConfig.register()
        val handle = AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, PREF_FILE)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
        aead = handle.getPrimitive(Aead::class.java)
        dataStore = DataStoreFactory.create(
            serializer = object : Serializer<VaultBlob> {
                override val defaultValue = VaultBlob()
                override suspend fun readFrom(input: InputStream): VaultBlob {
                    val encrypted = input.readBytes()
                    if (encrypted.isEmpty()) return VaultBlob()
                    val plain = aead.decrypt(encrypted, ASSOCIATED)
                    return json.decodeFromString(plain.decodeToString())
                }

                override suspend fun writeTo(t: VaultBlob, output: OutputStream) {
                    val plain = json.encodeToString(t).encodeToByteArray()
                    output.write(aead.encrypt(plain, ASSOCIATED))
                }
            },
            produceFile = { context.filesDir.resolve("vault-preferences.pb") },
        )
    }

    val blob: Flow<VaultBlob> = dataStore.data

    suspend fun update(block: (VaultBlob) -> VaultBlob) = withContext(io) {
        dataStore.updateData(block)
    }

    private companion object {
        const val KEYSET_NAME = "vault_keyset"
        const val PREF_FILE = "vault_tink"
        const val MASTER_KEY_URI = "android-keystore://iv_tink_master"
        val ASSOCIATED = "instavault-vault".toByteArray()
    }
}

@Singleton
class SecurityGateway @Inject constructor(
    private val store: VaultStore,
    @IoDispatcher private val io: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : PinVault, TransactionSigner, SqlCipherKey, SequenceStore, SessionRepository {

    override fun observe(): Flow<SessionSnapshot> = store.blob.map { it.toSession() }

    override suspend fun current(): SessionSnapshot = readOnce().toSession()

    override suspend fun passphrase(): ByteArray = withContext(io) {
        val existing = readOnce()
        if (existing.dbPassphraseB64.isNotEmpty()) {
            return@withContext Base64.getDecoder().decode(existing.dbPassphraseB64)
        }
        val bytes = ByteArray(PASSPHRASE_BYTES).also { java.security.SecureRandom().nextBytes(it) }
        store.update { blob ->
            if (blob.dbPassphraseB64.isNotEmpty()) {
                blob
            } else {
                blob.copy(dbPassphraseB64 = Base64.getEncoder().encodeToString(bytes))
            }
        }
        Base64.getDecoder().decode(readOnce().dbPassphraseB64)
    }

    override suspend fun next(): Long = withContext(io) {
        var issued = 0L
        store.update {
            issued = it.clientSeq + 1
            it.copy(clientSeq = issued)
        }
        issued
    }

    override suspend fun create(pin: String): Outcome<Unit> = withContext(defaultDispatcher) {
        if (pin.length != PIN_LENGTH || pin.any { !it.isDigit() }) {
            return@withContext appError(AppError.Validation.Recipient("PIN"))
        }
        val salt = ByteArray(SALT_BYTES).also { java.security.SecureRandom().nextBytes(it) }
        val hash = pbkdf2(pin, salt)
        store.update {
            it.copy(
                pinSaltB64 = Base64.getEncoder().encodeToString(salt),
                pinHashB64 = Base64.getEncoder().encodeToString(hash),
                pinAttempts = 0,
                lockoutUntilMs = 0,
            )
        }
        Outcome.Ok(Unit)
    }

    override suspend fun verify(pin: String): Outcome<Unit> = withContext(defaultDispatcher) {
        val blob = readOnce()
        val now = System.currentTimeMillis()
        if (blob.lockoutUntilMs > now) {
            return@withContext appError(AppError.Auth.LockedOut(blob.lockoutUntilMs))
        }
        if (blob.pinHashB64.isEmpty()) return@withContext appError(AppError.Auth.PinIncorrect(0))
        val salt = Base64.getDecoder().decode(blob.pinSaltB64)
        val expected = Base64.getDecoder().decode(blob.pinHashB64)
        val actual = pbkdf2(pin, salt)
        if (!MessageDigest.isEqual(expected, actual)) {
            val attempts = blob.pinAttempts + 1
            if (attempts >= WIPE_AT) {
                store.update { VaultBlob(deviceId = it.deviceId) }
                return@withContext appError(AppError.Auth.LockedOut(Long.MAX_VALUE))
            }
            val delay = LOCKOUTS.getOrElse(attempts - 1) { LOCKOUTS.last() }
            store.update { it.copy(pinAttempts = attempts, lockoutUntilMs = now + delay) }
            return@withContext appError(AppError.Auth.PinIncorrect(WIPE_AT - attempts))
        }
        store.update { it.copy(pinAttempts = 0, lockoutUntilMs = 0, locked = false) }
        Outcome.Ok(Unit)
    }

    override suspend fun change(current: String, next: String): Outcome<Unit> {
        val verified = verify(current)
        if (verified is Outcome.Err) return verified
        return create(next)
    }

    override suspend fun signWithPinKey(canonical: ByteArray): Outcome<SignedBytes> = withContext(defaultDispatcher) {
        sign(PIN_ALIAS, AuthMethod.PIN, canonical)
    }

    override suspend fun signWith(signature: Signature, canonical: ByteArray): Outcome<SignedBytes> =
        withContext(defaultDispatcher) {
            signature.update(canonical)
            Outcome.Ok(SignedBytes(signature.sign(), BIO_ALIAS, AuthMethod.BIO))
        }

    override suspend fun prepareBiometricSignature(): Outcome<Signature> = withContext(defaultDispatcher) {
        try {
            val key = privateKey(BIO_ALIAS) ?: return@withContext appError(AppError.Auth.BiometricUnavailable)
            val signature = Signature.getInstance("SHA256withECDSA")
            signature.initSign(key)
            Outcome.Ok(signature)
        } catch (_: android.security.keystore.KeyPermanentlyInvalidatedException) {
            appError(AppError.Auth.BiometricInvalidated)
        }
    }

    override suspend fun ensureKeys(attestationChallenge: ByteArray): Outcome<DeviceKeys> = withContext(defaultDispatcher) {
        try {
            val bioReady = generate(BIO_ALIAS, requireAuth = true, challenge = attestationChallenge)
            val pinReady = generate(PIN_ALIAS, requireAuth = false, challenge = attestationChallenge)
            if (!pinReady) return@withContext appError(AppError.Unknown)
            Outcome.Ok(
                DeviceKeys(
                    bioPublic = if (bioReady) publicKey(BIO_ALIAS) else "",
                    pinPublic = publicKey(PIN_ALIAS),
                    bioInvalidated = !bioReady,
                ),
            )
        } catch (_: Exception) {
            appError(AppError.Unknown)
        }
    }

    override fun fingerprint(signature: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(signature)
        return digest.joinToString("") { "%02x".format(it) }.take(FINGERPRINT_HEX)
    }

    override suspend fun setLocked(locked: Boolean) {
        store.update { it.copy(locked = locked) }
    }

    override suspend fun setOnboarded(phone: String, localOnly: Boolean) {
        store.update { it.copy(onboarded = true, phone = phone, localOnly = localOnly, locked = false) }
    }

    override suspend fun setBalanceMasked(masked: Boolean) {
        store.update { it.copy(balanceMasked = masked) }
    }

    override suspend fun setDigitStyle(style: app.instavault.model.DigitStyle) {
        store.update { it.copy(digitStyle = style.name) }
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        store.update { it.copy(dynamicColor = enabled) }
    }

    override suspend fun setScramblePin(enabled: Boolean) {
        store.update { it.copy(scramblePin = enabled) }
    }

    override suspend fun setStrongBiometric(enabled: Boolean) {
        store.update { it.copy(strongBiometric = enabled) }
    }

    override suspend fun setSyncPaused(paused: Boolean) {
        store.update { it.copy(autoSyncPaused = paused) }
    }

    override suspend fun setForceOffline(force: Boolean) {
        store.update { it.copy(forceOffline = force) }
    }

    override suspend fun setInjectedFailure(code: String?) {
        store.update { it.copy(injectedFailure = code.orEmpty()) }
    }

    override suspend fun injectedFailure(): String? = readOnce().injectedFailure.ifBlank { null }

    override suspend fun wipe() {
        store.update { VaultBlob() }
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        listOf(BIO_ALIAS, PIN_ALIAS).forEach { if (ks.containsAlias(it)) ks.deleteEntry(it) }
    }

    private suspend fun readOnce(): VaultBlob = store.blob.first()

    private fun sign(alias: String, method: AuthMethod, canonical: ByteArray): Outcome<SignedBytes> {
        val key = privateKey(alias) ?: return appError(AppError.Auth.BiometricUnavailable)
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(key)
        signature.update(canonical)
        return Outcome.Ok(SignedBytes(signature.sign(), alias, method))
    }

    private fun privateKey(alias: String): PrivateKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return ks.getKey(alias, null) as? PrivateKey
    }

    private fun publicKey(alias: String): String {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val cert = ks.getCertificate(alias) ?: return ""
        return Base64.getEncoder().encodeToString(cert.publicKey.encoded)
    }

    private fun generate(alias: String, requireAuth: Boolean, challenge: ByteArray): Boolean {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (ks.containsAlias(alias)) return true
        val preferStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        return try {
            generateOnce(alias, requireAuth, challenge, preferStrongBox)
            true
        } catch (error: Exception) {
            when {
                requireAuth && noBiometricEnrolled(error) -> false
                preferStrongBox && strongBoxProblem(error) -> generateWithoutStrongBox(alias, requireAuth, challenge)
                requireAuth -> false
                else -> throw error
            }
        }
    }

    private fun generateWithoutStrongBox(alias: String, requireAuth: Boolean, challenge: ByteArray): Boolean =
        try {
            generateOnce(alias, requireAuth, challenge, strongBox = false)
            true
        } catch (error: Exception) {
            if (requireAuth && (noBiometricEnrolled(error) || strongBoxProblem(error))) {
                false
            } else if (requireAuth) {
                false
            } else {
                throw error
            }
        }

    private fun generateOnce(alias: String, requireAuth: Boolean, challenge: ByteArray, strongBox: Boolean) {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE)
        generator.initialize(keySpec(alias, requireAuth, challenge, strongBox))
        generator.generateKeyPair()
    }

    private fun keySpec(
        alias: String,
        requireAuth: Boolean,
        challenge: ByteArray,
        strongBox: Boolean,
    ): KeyGenParameterSpec {
        val builder = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(requireAuth)
            .setInvalidatedByBiometricEnrollment(requireAuth)
            .setAttestationChallenge(challenge)
        if (requireAuth) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(-1)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && strongBox) {
            builder.setIsStrongBoxBacked(true)
        }
        return builder.build()
    }

    private fun noBiometricEnrolled(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            val message = current.message.orEmpty()
            if (message.contains("biometric", ignoreCase = true) && message.contains("enrolled", ignoreCase = true)) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun strongBoxProblem(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is StrongBoxUnavailableException) return true
            if (current.message.orEmpty().contains("StrongBox", ignoreCase = true)) return true
            current = current.cause
        }
        return false
    }

    private fun pbkdf2(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, HASH_BITS)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun VaultBlob.toSession() = SessionSnapshot(
        onboarded = onboarded,
        locked = locked || !onboarded,
        phone = phone.ifBlank { null },
        localOnly = localOnly,
        balanceMasked = balanceMasked,
        digitStyle = runCatching { app.instavault.model.DigitStyle.valueOf(digitStyle) }.getOrDefault(app.instavault.model.DigitStyle.FOLLOW_LOCALE),
        dynamicColor = dynamicColor,
        scramblePin = scramblePin,
        strongBiometric = strongBiometric,
        syncPaused = autoSyncPaused,
        forceOffline = forceOffline,
    )

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val BIO_ALIAS = "iv_sign_bio"
        const val PIN_ALIAS = "iv_sign_pin"
        const val PIN_LENGTH = 6
        const val SALT_BYTES = 16
        const val HASH_BITS = 256
        const val PBKDF2_ITERATIONS = 310_000
        const val PASSPHRASE_BYTES = 32
        const val FINGERPRINT_HEX = 16
        const val WIPE_AT = 10
        val LOCKOUTS = longArrayOf(30_000, 60_000, 300_000, 900_000, 900_000)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityBindings {
    @Binds abstract fun pin(impl: SecurityGateway): PinVault
    @Binds abstract fun signer(impl: SecurityGateway): TransactionSigner
    @Binds abstract fun key(impl: SecurityGateway): SqlCipherKey
    @Binds abstract fun sequence(impl: SecurityGateway): SequenceStore
    @Binds abstract fun session(impl: SecurityGateway): SessionRepository
}
