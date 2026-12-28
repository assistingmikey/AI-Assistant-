import { useCallback, useEffect, useState } from "react";
import {
  androidPlatform,
  readEcosystemHealth,
  requestNotificationAccess,
  requestCalendarPermission,
} from "../brain/platform";
import { Group } from "./Sheet";

const PERMISSIONS = [
  {
    id: "microphone",
    title: "Microphone",
    detail: "Voice input and wake-word listening.",
    action: "voice",
    known: true,
  },
  {
    id: "calendar",
    title: "Calendar",
    detail: "Read and add events to your phone calendar.",
    action: "calendar",
    known: true,
  },
  {
    id: "accessibility",
    title: "Accessibility service",
    detail: "Required for screen-aware phone actions and workflows.",
    action: "accessibility",
    known: true,
  },
  {
    id: "notificationAccess",
    title: "Notification access",
    detail: "Read and act on notifications when you explicitly allow it.",
    action: "notification_access",
    known: true,
  },
  {
    id: "notifications",
    title: "Notifications",
    detail: "Show reminders and task updates.",
    action: "notifications",
    known: true,
  },
];

export default function FullAccess({ onNavigate }) {
  const [health, setHealth] = useState(null);
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState("");

  const refresh = useCallback(async () => {
    const result = await readEcosystemHealth();
    setHealth(result?.ok ? result : null);
  }, []);

  useEffect(() => {
    let disposed = false;
    const read = () => {
      if (document.visibilityState === "hidden") return;
      void readEcosystemHealth().then((result) => {
        if (!disposed) setHealth(result?.ok ? result : null);
      });
    };
    read();
    document.addEventListener("visibilitychange", read);
    return () => {
      disposed = true;
      document.removeEventListener("visibilitychange", read);
    };
  }, []);

  const open = async (item) => {
    setNote("");
    if (item.action === "voice") return onNavigate("voice");
    setBusy(item.id);
    try {
      const result =
        item.action === "calendar"
          ? await requestCalendarPermission()
          : item.action === "notification_access"
            ? await requestNotificationAccess()
            : await androidPlatform.system.control(
                item.action === "accessibility" ? "accessibility" : "app_permissions",
              );
      setNote(result?.summary || "Returned from Android settings. Refresh to check the status.");
    } finally {
      setBusy("");
      await refresh();
    }
  };

  const status = (id) => {
    if (!health) return "Not verified";
    const value = health.permissions?.[id];
    return value === true ? "Granted" : value === false ? "Needs approval" : "Not reported";
  };

  return (
    <>
      <Group title="Permission status">
        <div className="sp-field">
          <p className="sp-desc">
            Each permission stays under your control. Android may show a system prompt or
            a settings screen; JARVIS cannot grant special access by itself.
          </p>
          <button type="button" className="sp-btn" onClick={() => void refresh()}>
            Refresh status
          </button>
        </div>
        {PERMISSIONS.map((item) => {
          const value = health?.permissions?.[item.id];
          const granted = value === true;
          return (
            <div className="sp-field" key={item.id}>
              <div className="sp-row">
                <span className="sp-label">{item.title}</span>
                <span className={`sp-lamp ${granted ? "sp-lamp--on" : "sp-lamp--warn"}`}>
                  {status(item.id)}
                </span>
              </div>
              <p className="sp-desc">{item.detail}</p>
              <button
                type="button"
                className="sp-btn"
                disabled={busy === item.id}
                onClick={() => void open(item)}
              >
                {busy === item.id ? "Opening…" : granted ? "Review settings" : "Set up"}
              </button>
            </div>
          );
        })}
        {!health && (
          <p className="sp-desc">
            Live permission status is available inside the installed Android app. The
            web preview cannot read Android permission state.
          </p>
        )}
        {note && <p className="sp-desc" role="status">{note}</p>}
      </Group>
      <Group title="Background operation">
        <div className="sp-field">
          <div className="sp-row">
            <span className="sp-label">Battery optimization</span>
            <span className={`sp-lamp ${health?.batteryExempt ? "sp-lamp--on" : "sp-lamp--warn"}`}>
              {health ? (health.batteryExempt ? "Exempt" : "Restricted by default") : "Not verified"}
            </span>
          </div>
          <p className="sp-desc">
            Android may limit background activity. This status does not guarantee
            uninterrupted background operation.
          </p>
          <button
            type="button"
            className="sp-btn"
            onClick={async () => {
              const result = await androidPlatform.system.control("background");
              setNote(result?.summary || "");
            }}
          >
            Open background settings
          </button>
        </div>
      </Group>
      <Group title="Other app permissions">
        <div className="sp-field">
          <p className="sp-desc">
            Camera, contacts, SMS, calling and other permissions are not individually
            reported by the current health service. Review them in Android's app settings;
            only enable what you intend to use.
          </p>
          <button
            type="button"
            className="sp-btn"
            onClick={async () => {
              const result = await androidPlatform.system.control("app_permissions");
              setNote(result?.summary || "");
            }}
          >
            Open app permissions
          </button>
        </div>
      </Group>
    </>
  );
}
