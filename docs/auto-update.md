# Auto-update setup

> 🇮🇹 In breve: gli aggiornamenti automatici funzionano solo se le release sono
> firmate con una chiave tua. La chiave privata va nei "secrets" del repository,
> mai nel codice. Senza chiave le release funzionano lo stesso, ma senza auto-update.

The launcher asks GitHub for
`releases/latest/download/latest.json` at start-up (no other data is sent). If a newer
version is there, it offers to install it, but only if the file is signed with the
key whose public half is built into the launcher. This stops anyone from pushing a
fake update.

## One-time setup

1. On a computer with Node.js:
   ```sh
   cd launcher
   npx tauri signer generate -w mv-updater.key
   ```
   Choose a password (or leave it empty). This writes `mv-updater.key` (private) and
   `mv-updater.key.pub` (public). **Never commit the private key.**
2. In GitHub: **Settings → Secrets and variables → Actions**
   - Secret `TAURI_SIGNING_PRIVATE_KEY` = contents of `mv-updater.key`
   - Secret `TAURI_SIGNING_PRIVATE_KEY_PASSWORD` = the password (if any)
   - Variable `TAURI_UPDATER_PUBKEY` = contents of `mv-updater.key.pub`
3. Keep a backup of the private key. If it is lost, installed launchers can no
   longer be updated automatically and users must download the new version by hand.

## Publishing a version

1. Raise `version` in `launcher/src-tauri/tauri.conf.json` and `launcher/package.json`.
2. Commit, then push a tag with the same number: `git tag v0.2.0 && git push origin v0.2.0`.
3. The **Launcher release** workflow builds all platforms, signs them, writes
   `latest.json` and publishes the GitHub Release. The website's download buttons
   always point to the latest release, so they update by themselves.
