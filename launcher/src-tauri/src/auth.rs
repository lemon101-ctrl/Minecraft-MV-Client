//! Microsoft / Minecraft sign-in.
//!
//! Privacy by design: the launcher talks directly to Microsoft, Xbox Live and
//! Minecraft services. The long-lived sign-in token is stored only in the
//! operating system's credential store (Windows Credential Manager, macOS
//! Keychain, Linux Secret Service) on the player's own computer. MV Client has
//! no server and never receives any account data.

use crate::net;
use crate::paths::Paths;
use anyhow::{anyhow, bail, Context, Result};
use serde::{Deserialize, Serialize};
use serde_json::json;

const KEYRING_SERVICE: &str = "MV Client";
const DEVICE_CODE_URL: &str = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode";
const TOKEN_URL: &str = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
const SCOPE: &str = "XboxLive.signin offline_access";

/// Azure application (client) ID. Set at build time with the
/// `MV_AZURE_CLIENT_ID` environment variable (see docs/microsoft-login.md).
pub fn client_id() -> Option<&'static str> {
    option_env!("MV_AZURE_CLIENT_ID").filter(|s| !s.is_empty())
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct Account {
    pub uuid: String,
    pub name: String,
}

#[derive(Serialize, Deserialize, Default)]
pub struct AccountStore {
    pub accounts: Vec<Account>,
    pub selected: Option<String>,
}

impl AccountStore {
    pub fn load(paths: &Paths) -> Self {
        std::fs::read_to_string(paths.accounts_file())
            .ok()
            .and_then(|s| serde_json::from_str(&s).ok())
            .unwrap_or_default()
    }
    pub fn save(&self, paths: &Paths) -> Result<()> {
        std::fs::create_dir_all(&paths.root)?;
        std::fs::write(paths.accounts_file(), serde_json::to_string_pretty(self)?)?;
        Ok(())
    }
    pub fn upsert(&mut self, a: Account) {
        self.accounts.retain(|x| x.uuid != a.uuid);
        self.selected = Some(a.uuid.clone());
        self.accounts.push(a);
    }
}

// ------------------------------------------------------------ secret store

fn store_refresh_token(paths: &Paths, uuid: &str, token: &str) -> Result<()> {
    match keyring::Entry::new(KEYRING_SERVICE, uuid).and_then(|e| e.set_password(token)) {
        Ok(()) => Ok(()),
        // Some Linux desktops have no Secret Service: fall back to a file only
        // the current user can read.
        Err(_) => {
            let file = paths.secrets_fallback_file();
            let mut map: std::collections::HashMap<String, String> = std::fs::read_to_string(&file)
                .ok()
                .and_then(|s| serde_json::from_str(&s).ok())
                .unwrap_or_default();
            map.insert(uuid.to_string(), token.to_string());
            std::fs::write(&file, serde_json::to_string(&map)?)?;
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                std::fs::set_permissions(&file, std::fs::Permissions::from_mode(0o600))?;
            }
            Ok(())
        }
    }
}

fn load_refresh_token(paths: &Paths, uuid: &str) -> Option<String> {
    if let Ok(t) = keyring::Entry::new(KEYRING_SERVICE, uuid).and_then(|e| e.get_password()) {
        return Some(t);
    }
    std::fs::read_to_string(paths.secrets_fallback_file())
        .ok()
        .and_then(|s| serde_json::from_str::<std::collections::HashMap<String, String>>(&s).ok())
        .and_then(|m| m.get(uuid).cloned())
}

pub fn forget(paths: &Paths, uuid: &str) {
    if let Ok(e) = keyring::Entry::new(KEYRING_SERVICE, uuid) {
        let _ = e.delete_credential();
    }
    let file = paths.secrets_fallback_file();
    if let Some(mut map) = std::fs::read_to_string(&file)
        .ok()
        .and_then(|s| serde_json::from_str::<std::collections::HashMap<String, String>>(&s).ok())
    {
        map.remove(uuid);
        let _ = std::fs::write(&file, serde_json::to_string(&map).unwrap_or_default());
    }
}

// ------------------------------------------------------------- device code

#[derive(Deserialize, Serialize, Clone, Debug)]
pub struct DeviceCode {
    pub device_code: String,
    pub user_code: String,
    pub verification_uri: String,
    pub expires_in: u64,
    pub interval: u64,
}

pub async fn start_device_login() -> Result<DeviceCode> {
    let cid = client_id().ok_or_else(|| anyhow!("MICROSOFT_LOGIN_NOT_CONFIGURED"))?;
    let resp = net::client()
        .post(DEVICE_CODE_URL)
        .form(&[("client_id", cid), ("scope", SCOPE)])
        .send()
        .await?;
    if !resp.status().is_success() {
        bail!("Microsoft device login failed: {}", resp.text().await.unwrap_or_default());
    }
    Ok(resp.json().await?)
}

#[derive(Deserialize)]
struct MsToken {
    access_token: String,
    refresh_token: String,
}

#[derive(Deserialize)]
struct MsError {
    error: String,
}

/// Waits until the player has approved the code in the browser, then signs in.
pub async fn finish_device_login(paths: &Paths, code: &DeviceCode) -> Result<(Account, String)> {
    let cid = client_id().ok_or_else(|| anyhow!("MICROSOFT_LOGIN_NOT_CONFIGURED"))?;
    let mut interval = code.interval.max(1);
    let deadline = std::time::Instant::now() + std::time::Duration::from_secs(code.expires_in);
    loop {
        if std::time::Instant::now() > deadline {
            bail!("LOGIN_EXPIRED");
        }
        tokio::time::sleep(std::time::Duration::from_secs(interval)).await;
        let resp = net::client()
            .post(TOKEN_URL)
            .form(&[
                ("grant_type", "urn:ietf:params:oauth:grant-type:device_code"),
                ("client_id", cid),
                ("device_code", code.device_code.as_str()),
            ])
            .send()
            .await?;
        if resp.status().is_success() {
            let t: MsToken = resp.json().await?;
            return complete_login(paths, &t).await;
        }
        let err: MsError = resp.json().await.unwrap_or(MsError { error: "unknown".into() });
        match err.error.as_str() {
            "authorization_pending" => {}
            "slow_down" => interval += 5,
            "authorization_declined" => bail!("LOGIN_DECLINED"),
            "expired_token" => bail!("LOGIN_EXPIRED"),
            other => bail!("Microsoft login error: {other}"),
        }
    }
}

async fn complete_login(paths: &Paths, t: &MsToken) -> Result<(Account, String)> {
    let mc = minecraft_token(&t.access_token).await?;
    let profile = profile(&mc).await?;
    store_refresh_token(paths, &profile.uuid, &t.refresh_token)?;
    Ok((profile, mc))
}

/// Returns a fresh Minecraft access token for a saved account.
pub async fn refresh(paths: &Paths, uuid: &str) -> Result<(Account, String)> {
    let cid = client_id().ok_or_else(|| anyhow!("MICROSOFT_LOGIN_NOT_CONFIGURED"))?;
    let rt = load_refresh_token(paths, uuid).ok_or_else(|| anyhow!("LOGIN_REQUIRED"))?;
    let resp = net::client()
        .post(TOKEN_URL)
        .form(&[
            ("grant_type", "refresh_token"),
            ("client_id", cid),
            ("refresh_token", rt.as_str()),
            ("scope", SCOPE),
        ])
        .send()
        .await?;
    if !resp.status().is_success() {
        bail!("LOGIN_REQUIRED");
    }
    let t: MsToken = resp.json().await?;
    complete_login(paths, &t).await
}

// ----------------------------------------------------- xbox -> minecraft

#[derive(Deserialize)]
#[serde(rename_all = "PascalCase")]
struct XboxResponse {
    token: String,
    display_claims: XboxClaims,
}

#[derive(Deserialize)]
struct XboxClaims {
    xui: Vec<XboxUser>,
}

#[derive(Deserialize)]
struct XboxUser {
    uhs: String,
}

async fn minecraft_token(ms_access: &str) -> Result<String> {
    let xbl: XboxResponse = net::client()
        .post("https://user.auth.xboxlive.com/user/authenticate")
        .json(&json!({
            "Properties": {"AuthMethod": "RPS", "SiteName": "user.auth.xboxlive.com", "RpsTicket": format!("d={ms_access}")},
            "RelyingParty": "http://auth.xboxlive.com",
            "TokenType": "JWT"
        }))
        .send()
        .await?
        .error_for_status()
        .context("Xbox Live sign-in")?
        .json()
        .await?;

    let resp = net::client()
        .post("https://xsts.auth.xboxlive.com/xsts/authorize")
        .json(&json!({
            "Properties": {"SandboxId": "RETAIL", "UserTokens": [xbl.token]},
            "RelyingParty": "rp://api.minecraftservices.com/",
            "TokenType": "JWT"
        }))
        .send()
        .await?;
    if resp.status() == reqwest::StatusCode::UNAUTHORIZED {
        let v: serde_json::Value = resp.json().await.unwrap_or_default();
        match v.get("XErr").and_then(|x| x.as_u64()) {
            Some(2148916233) => bail!("NO_XBOX_ACCOUNT"),
            Some(2148916238) => bail!("CHILD_ACCOUNT"),
            _ => bail!("Xbox Live authorization failed"),
        }
    }
    let xsts: XboxResponse = resp.error_for_status()?.json().await?;
    let uhs = xsts.display_claims.xui.first().map(|u| u.uhs.clone()).unwrap_or_default();

    #[derive(Deserialize)]
    struct McLogin {
        access_token: String,
    }
    let mc: McLogin = net::client()
        .post("https://api.minecraftservices.com/authentication/login_with_xbox")
        .json(&json!({ "identityToken": format!("XBL3.0 x={uhs};{}", xsts.token) }))
        .send()
        .await?
        .error_for_status()
        .context("Minecraft services sign-in (is the Azure app approved by Mojang?)")?
        .json()
        .await?;
    Ok(mc.access_token)
}

async fn profile(mc_token: &str) -> Result<Account> {
    #[derive(Deserialize)]
    struct Profile {
        id: String,
        name: String,
    }
    let resp = net::client()
        .get("https://api.minecraftservices.com/minecraft/profile")
        .bearer_auth(mc_token)
        .send()
        .await?;
    if resp.status() == reqwest::StatusCode::NOT_FOUND {
        bail!("NO_MINECRAFT_LICENSE");
    }
    let p: Profile = resp.error_for_status()?.json().await?;
    Ok(Account { uuid: p.id, name: p.name })
}
