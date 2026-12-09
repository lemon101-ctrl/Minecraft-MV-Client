# Microsoft sign-in setup

> 🇮🇹 In breve: il launcher è già pronto per l'accesso con Microsoft, ma serve un
> "ID applicazione" registrato da te su Azure e approvato da Mojang. Finché non c'è,
> il pulsante "Accedi" mostra un messaggio chiaro e il resto del launcher funziona.

The launcher signs in with the **device-code flow**: it shows a short code, the user
types it on microsoft.com, and the launcher never sees the password. After that it
exchanges tokens with Xbox Live and `api.minecraftservices.com`, exactly like the
official launcher. The refresh token is kept in the operating system's keychain
(Windows Credential Manager, macOS Keychain, Secret Service on Linux) on the user's PC.
Nothing is sent to any MV server, because there is none.

## 1. Register an app in Microsoft Entra (Azure)

1. Open <https://portal.azure.com> and sign in with a Microsoft account
   (it may ask you to create a free Azure account / directory first).
2. Go to **Microsoft Entra ID → App registrations → New registration**.
3. Name: `MV Client`. Supported account types: **Personal Microsoft accounts only**.
4. Redirect URI: platform **Public client/native (mobile & desktop)**,
   value `https://login.microsoftonline.com/common/oauth2/nativeclient`.
5. After creating it, open **Authentication** and set
   **Allow public client flows → Yes** (required for the device code). Save.
6. Copy the **Application (client) ID** (a UUID).

No client secret is needed: a desktop app cannot keep one, and the device flow
doesn't use one.

## 2. Ask Mojang to allow the app to use the Minecraft API

New app IDs are blocked from `api.minecraftservices.com` until Mojang reviews them.
Submit the client ID through Microsoft's official review form
(<https://aka.ms/mce-reviewappid>). Approval can take days or weeks.
Until it is approved, sign-in will fail at the last step with an "invalid app" error.

The form asks for contact details for Mojang's review: they are not published on the
app or in this repository.

## 3. Give the ID to the build

In the GitHub repository: **Settings → Secrets and variables → Actions → New
repository secret**, name `MV_AZURE_CLIENT_ID`, value the UUID from step 1.

The release workflow passes it to the compiler; it ends up inside the launcher
binary (a client ID is public by nature, it is not a password).
For a local build: `MV_AZURE_CLIENT_ID=<uuid> npm run tauri build`.

## Error codes shown by the launcher

| Code | Meaning |
| --- | --- |
| `MICROSOFT_LOGIN_NOT_CONFIGURED` | The build has no client ID (step 3). |
| `NO_XBOX_ACCOUNT` | The Microsoft account has no Xbox profile yet: create one on xbox.com. |
| `CHILD_ACCOUNT` | A child account must be added to a Microsoft family first. |
| `NO_MINECRAFT_LICENSE` | The account does not own Minecraft: Java Edition. |
| `LOGIN_REQUIRED` | The saved session expired: sign in again. |
