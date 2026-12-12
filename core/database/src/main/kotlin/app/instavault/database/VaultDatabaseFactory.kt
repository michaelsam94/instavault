package app.instavault.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import app.instavault.domain.port.IoDispatcher
import app.instavault.domain.port.SqlCipherKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SQLiteConnection
import net.zetetic.database.sqlcipher.SQLiteDatabaseHook
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VaultDatabaseFactory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val key: SqlCipherKey,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val mutex = Mutex()
    private var database: InstaVaultDatabase? = null

    suspend fun get(): InstaVaultDatabase = mutex.withLock {
        database ?: open().also { database = it }
    }

    suspend fun closeAndDelete() {
        mutex.withLock {
            database?.close()
            database = null
            withContext(io) {
                context.deleteDatabase(NAME)
            }
        }
    }

    private suspend fun open(): InstaVaultDatabase = withContext(io) {
        System.loadLibrary("sqlcipher")
        val passphrase = key.passphrase()
        val hook = object : SQLiteDatabaseHook {
            override fun preKey(connection: SQLiteConnection) {
                connection.execute("PRAGMA cipher_default_kdf_iter = $KDF_ITERATIONS", null, null)
            }

            override fun postKey(connection: SQLiteConnection) = Unit
        }
        val factory = SupportOpenHelperFactory(passphrase, hook, true)
        Room.databaseBuilder(context, InstaVaultDatabase::class.java, NAME)
            .openHelperFactory(factory)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
    }

    private companion object {
        const val NAME = "instavault.db"
        const val KDF_ITERATIONS = 64_000
    }
}
