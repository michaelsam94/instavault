# InstaVault

Simulator — no real money is moved.

**Instant transfers. Even offline.**

**[Download the mock APK](https://github.com/michaelsam94/instavault/releases/latest/download/instavault-mock-debug.apk)**

InstaVault is an Android wallet and instant-transfer simulator. Balances, billers, and settlement come from a simulated backend. The **SIMULATOR** badge stays in the top bar so the app is never mistaken for a real bank.

![Wallet home while offline, with a queued transfer](docs/screenshots/wallet.png)

## Features in this build

The mock flavor runs entirely on the phone. The screenshot above is that build, offline, after a transfer was signed and queued.

- **Onboarding.** Egyptian mobile number (`01` followed by `0`, `1`, `2`, or `5`, then 8 digits), a simulated OTP shown on screen, and a 6-digit PIN. No SMS permission.
- **Virtual accounts.** Four pre-funded EGP accounts: Salary, Savings, Everyday, and Mobile Wallet. Amounts are stored as integer piasters (1 EGP = 100 piasters), never as floating point.
- **Balance.** Total is masked as `EGP ••••` until you tap Show. Available balance is the ledger minus holds. Pending shows money sitting in the offline queue.
- **Send.** Transfer to a saved beneficiary such as `sara@instavault`, from a linked account, after PIN step-up.
- **Offline queue.** With the network forced offline, a transfer is signed on the device, held against the local balance, and listed as **Queued offline**. Cancel releases the hold immediately. The offline exposure cap is EGP 5,000 and at most 10 queued items.
- **Sync.** **Sync now** runs the unique WorkManager job `outbox-sync`. Items settle in order through the in-process engine. The same idempotency key prevents a double debit. A summary notification reports the result.
- **Signing keys.** `iv_sign_pin` signs after the PIN check. `iv_sign_bio` is created when the device has a strong biometric enrolled. On an emulator with no fingerprint, setup continues with the PIN key instead of crashing.
- **Persistence.** Room on SQLCipher is the database the UI reads. The PIN is stored only as a PBKDF2 hash inside a Tink-encrypted store. The SQLCipher passphrase never leaves that store.

## Product map

| Area | In this build |
| --- | --- |
| Phone, simulated OTP, PIN, and provisioned accounts | Yes |
| SIMULATOR badge and masked balance | Yes |
| Send to a saved beneficiary | Yes |
| Offline hold, queue, cancel, and ordered sync | Yes |
| PIN and biometric keystore keys | Yes. Biometric key requires an enrolled fingerprint |
| App lock after the process is stopped | Unlock with the PIN |
| English and Egyptian Arabic, Eastern Arabic digits | Locale files are declared. The current screens are English |
| IBAN check, bank-code chip, and IBAN camera scan | Domain validator and the official test vector are in the project. The scan screen is not in this build |
| Dynamic QR, photo picker, and static receive code | Codec and tests are in the project. The camera screen is not in this build |
| Bill pay | Biller records are seeded. The bill-pay screens are not in this build |
| Spending charts and PDF receipts | Not in this build |
| Tablet list-detail layouts | Not in this build |
| `sim` flavor talking to an HTTPS simulator | Flavor exists. This APK uses the in-process `mock` engine |

## Download the APK

Each push to `main` publishes the mock debug APK on [Releases](https://github.com/michaelsam94/instavault/releases). This link always downloads the newest build:

**[instavault-mock-debug.apk](https://github.com/michaelsam94/instavault/releases/latest/download/instavault-mock-debug.apk)**

Install it:

```bash
adb install -r instavault-mock-debug.apk
```

Pull requests still build the same APK and keep it for 14 days as the **instavault-mock-debug** artifact on the [Build APK workflow](https://github.com/michaelsam94/instavault/actions/workflows/build-apk.yml). They are not published as releases. You can also start a build from that page with **Run workflow**.

## Build it yourself

Requirements: JDK 17 and Android SDK platform `android-37.2`. `minSdk` is 26. `targetSdk` is 36.

```bash
./gradlew :app:assembleMockDebug
```

The APK is written to `app/build/outputs/apk/mock/debug/app-mock-debug.apk`.

Domain tests:

```bash
./gradlew :core:domain:test
```

`local.properties` is only for your machine's SDK path and is not in the repository.
