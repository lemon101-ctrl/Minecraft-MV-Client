// Thin bridge to the Rust side. When opened in a normal browser (design
// preview), a mock backend with demo data is used instead.
export interface Settings {
  language: string;
  memory_mb: number;
  java_path: string;
  jvm_args: string;
  version: string;
  mv_mode: boolean;
  show_snapshots: boolean;
  show_old: boolean;
  shaders: boolean;
  dynamic_fps: boolean;
  hide_on_launch: boolean;
  launch_mode: "official" | "direct" | string;
  official_notice_seen: boolean;
}
export interface AppInfo {
  version: string;
  os: string;
  arch: string;
  total_memory_mb: number;
  recommended_memory_mb: number;
  data_dir: string;
  login_configured: boolean;
}
export type Support = "full" | "performance" | "vanilla";
export interface VersionItem { id: string; kind: string; release_time?: string; support: Support }
export interface VersionList { latest_release: string; versions: VersionItem[]; support_known: boolean }
export interface Account { uuid: string; name: string }
export interface AccountStore { accounts: Account[]; selected?: string | null }
export interface DeviceCode { user_code: string; verification_uri: string; expires_in: number; interval: number }
export interface Progress { stage: string; done: number; total: number }
export interface LaunchInfo { mv: boolean; skipped_mods: string[] }

export const isTauri = "__TAURI_INTERNALS__" in window;

type Handler<T> = (payload: T) => void;

async function tauriInvoke<T>(cmd: string, args?: Record<string, unknown>): Promise<T> {
  const { invoke } = await import("@tauri-apps/api/core");
  return invoke<T>(cmd, args);
}

export async function on<T>(event: string, handler: Handler<T>) {
  if (isTauri) {
    const { listen } = await import("@tauri-apps/api/event");
    await listen<T>(event, (e) => handler(e.payload));
  } else {
    mockListeners[event] = [...(mockListeners[event] ?? []), handler as Handler<unknown>];
  }
}

// ---------------------------------------------------------------- mock
const mockListeners: Record<string, Handler<unknown>[]> = {};
const emit = (ev: string, p: unknown) => (mockListeners[ev] ?? []).forEach((h) => h(p));
let mockSettings: Settings = {
  language: "auto", memory_mb: 4096, java_path: "", jvm_args: "", version: "", mv_mode: true,
  show_snapshots: false, show_old: false, shaders: true, dynamic_fps: true, hide_on_launch: true,
  launch_mode: "official", official_notice_seen: false,
};
let mockAccounts: AccountStore = { accounts: [{ uuid: "5b1f0c2e9a7d4e7a8c1d2b3a4f5e6d7c", name: "Steve_MV" }], selected: "5b1f0c2e9a7d4e7a8c1d2b3a4f5e6d7c" };
const mockVersions = (): VersionList => {
  const rel: [string, Support][] = [["26.4", "full"], ["26.3", "full"], ["26.2", "full"], ["26.1.2", "full"], ["1.21.11", "full"], ["1.21.10", "full"], ["1.21.8", "full"], ["1.21.4", "full"], ["1.20.1", "full"], ["1.19.4", "full"], ["1.18.2", "full"], ["1.16.5", "full"], ["1.12.2", "vanilla"], ["1.8.9", "vanilla"], ["1.7.10", "vanilla"]];
  return {
    latest_release: "26.4",
    support_known: true,
    versions: [
      { id: "26.5-snapshot-2", kind: "snapshot", release_time: "2026-12-02T10:00:00+00:00", support: "vanilla" },
      ...rel.map(([id, support], i) => ({ id, kind: "release", release_time: new Date(Date.UTC(2026, 11 - i, 1)).toISOString(), support })),
      { id: "b1.7.3", kind: "old_beta", release_time: "2011-07-08T00:00:00+00:00", support: "vanilla" as Support },
    ],
  };
};
async function mock<T>(cmd: string, args?: Record<string, unknown>): Promise<T> {
  await new Promise((r) => setTimeout(r, 120));
  switch (cmd) {
    case "app_info":
      return { version: "0.1.0", os: "preview", arch: "x86_64", total_memory_mb: 8192, recommended_memory_mb: 2560, data_dir: "~/MVClient", login_configured: false } as T;
    case "get_settings": return { ...mockSettings } as T;
    case "save_settings": mockSettings = args!.settings as Settings; return undefined as T;
    case "list_versions": return mockVersions() as T;
    case "accounts": return mockAccounts as T;
    case "select_account": mockAccounts.selected = args!.uuid as string; return undefined as T;
    case "remove_account": mockAccounts.accounts = mockAccounts.accounts.filter((a) => a.uuid !== args!.uuid); return undefined as T;
    case "login_start":
      setTimeout(() => {
        mockAccounts.accounts.push({ uuid: "aa11bb22cc33dd44ee55ff6677889900", name: "Alex_MV" });
        mockAccounts.selected = "aa11bb22cc33dd44ee55ff6677889900";
        emit("login-done", { ok: true, account: { uuid: "aa11bb22cc33dd44ee55ff6677889900", name: "Alex_MV" } });
      }, 4000);
      return { user_code: "MV7K-Q2PX", verification_uri: "https://www.microsoft.com/link", expires_in: 900, interval: 5 } as T;
    case "launch_official": {
      for (const [stage, total] of [["version", 1], ["mods", 7], ["official", 1]] as [string, number][]) {
        emit("progress", { stage, done: total, total });
        await new Promise((r) => setTimeout(r, 300));
      }
      return { mv: true, skipped_mods: [] } as T;
    }
    case "launch": {
      const stages: [string, number][] = [["version", 1], ["libraries", 64], ["assets", 380], ["mods", 7], ["java", 120]];
      for (const [stage, total] of stages) {
        for (let d = 0; d <= total; d += Math.ceil(total / 12)) {
          emit("progress", { stage, done: Math.min(d, total), total });
          await new Promise((r) => setTimeout(r, 60));
        }
      }
      emit("game-started", null);
      ["[main/INFO]: Loading Minecraft 26.4 with Fabric Loader", "[main/INFO]: Loading 63 mods", "[Render thread/INFO]: Sodium renderer ready"].forEach((l) => emit("game-log", l));
      return { mv: true, skipped_mods: [] } as T;
    }
  }
  throw new Error(`mock: ${cmd}`);
}

export const call = <T>(cmd: string, args?: Record<string, unknown>) => (isTauri ? tauriInvoke<T>(cmd, args) : mock<T>(cmd, args));

export async function openUrl(url: string) {
  if (isTauri) (await import("@tauri-apps/plugin-opener")).openUrl(url);
  else window.open(url, "_blank", "noopener");
}
export async function openPath(path: string) {
  if (isTauri) (await import("@tauri-apps/plugin-opener")).openPath(path);
}
