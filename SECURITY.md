# Privacy and security

## Scope

The participant reports approval for their own academic records and linked course pages. The Firefox extension reads only the selected dashboard courses, sequentially, over same-origin HTTPS without following redirects or retrying denied requests. Close stops the read. The portal controls TLS, manual sign-in, authentication challenges, expiry and logout. Never send credentials through chat, terminal commands, screenshots or logs. Use a personal device. Anyone who can open the app can access saved profiles.

The separate session-check Activity opens a fixed HTTPS address in the default browser. The release variant does not include the development extension receiver or the local sync service. The offline lab has its own fictional schema and demo profile.

## Embedded sync

The participant reports operator approval for personal, read-only academic retrieval after manual authentication. Sync semester uses the official HTTPS portal in private GeckoView. Browser login saving and Android autofill are disabled. The app stores USN and DOB together in an AES-GCM encrypted file excluded from backups. The key requires an unlocked device. Only a validated top-level private extension port on the official HTTPS portal can request the fields. The extension checks the login form and fills those two fields without submitting. CAPTCHA and secondary verification stay manual. Forgetting credentials deletes the encrypted file and login key while preserving offline academic data and its separate account key. The bundled reader uses the browser session for same-origin requests. Credentials and session headers are excluded from the academic transfer. Denial, expiry or rate limiting stops the read. The release extension matches only the official portal. The debug manifest also allows loopback for instrumentation with fictional pages.

## Optional Firefox login autofill in the debug pilot

The owner explicitly chose app-managed USN and DOB autofill in this version. The app encrypts the two values with Android Keystore AES-GCM in private preferences using a key that requires the device to be unlocked. The app does not save a secondary verification code or ask for CAPTCHA answers. Setup uses a secure dialog. The paired Firefox extension receives the values in memory only for a requested sync and fills the official portal's USN and date selectors. The user checks and submits the form. Browser history, autofill and browser synchronization remain subject to Firefox settings.

Home → Manage → Forget login details clears the app's saved fields, local pairing and key. Pair Firefox again resets the pairing. Neither operation deletes saved courses. Use Settings → Delete imported semester to remove a semester, and the official portal's logout to end the browser session. Android Settings → Apps → MSRITian → Storage → Clear data clears the app's data and keys. Uninstall the temporary extension separately by restarting Firefox. Keep USB debugging disabled outside development sessions.

## Firefox fallback connection

The debug pilot declares INTERNET and data-sync foreground service permissions. After a user gesture it listens on 127.0.0.1:37851 for up to five minutes. It never binds to a LAN interface. The loopback HTTP framing carries encrypted messages. Do not expose this port over USB or proxy it. The Firefox extension's localhost permission is needed for the background request. Only the fixed local path is used. A new random request ID is passed in the official login URL fragment. No student information or authentication secret is placed in that URL.

The temporary extension is built with the Android installation's public P-256 key. Extension-to-app packets use ephemeral ECDH, SHA-256 and AES-GCM. Initial pairing requires an eight-digit app code, limited to three failed guesses in one running sync. The extension keeps a random pairing key in Firefox extension-local storage. The app stores its copy encrypted. The key authenticates new requests inside the sealed messages and encrypts replies. The pairing key is independent of the portal. Only the originating tab may start the automatic read once. A matching roster and semester allow automatic saving. Unfamiliar rosters or dates needing review open a preview on return. Use the future-date option only if you consent to exclude those dates.

## Manual fallback

The public-key envelope by itself does not prove origin. The manual Android Sharesheet path always requires review. Choose MSRITian import only. Compressed data is bounded before parsing. Preview validity is 15 minutes from the start of the read. The transfer carries academic data and a semester estimate, without login fields, cookies or verification data. A previous record missing from an update blocks that update. The database is private Room storage excluded from backups. No server account, analytics or advertising is used.
