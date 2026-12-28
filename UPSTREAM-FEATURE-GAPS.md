# Feature gap check before replacing the prototype

This compares the current prototype work with the pinned Tauri app. It is a porting
checklist, not a claim that either implementation has passed device acceptance.

| Area | Pinned Tauri app | Prototype work to preserve / next action |
|---|---|---|
| Main interface | React HUD with Modern and Iron Man looks | Preserve the visual direction already approved in the prototype; do not replace it with a default screen without review. |
| Android permissions | Native plugin and per-feature settings | Reconcile the prototype's Full access entry with Tauri's permission/settings flows; request only permissions the user chooses. |
| Photo/PDF/text attachments | Existing photo, PDF and text-file flow | Keep the current supported formats and ensure file contents stay labelled as untrusted input, not instructions. |
| Instagram chat preparation | Direct Instagram messaging is limited to replying to that person's notification | Port the prototype's exact-visible-inbox-row opening and message-field preparation as a separate, guarded feature. It must never press Send. |
| Phone automation | Accessibility operator with observe/tap/type/scroll primitives | Keep native approvals and risk checks; do not expose raw primitives as unrestricted WebView actions. |
| PC and TV | PC pairing and TV/LAN controls are present in the architecture | Validate pairing and device control on actual hardware before calling them complete. |
| Background operation | Wake-word service, routines and notifications exist | Test battery restrictions, restart behavior and lock-screen behavior on the target phone. |
| App identity | Upstream defaults to product name JARVIS and application ID `com.jarvis.app` | Keep the current app identity unchanged during staging. Reconcile product name, package ID and upgrade compatibility before a migration release. |

## Security gates before broad phone control

The supplied source's `docs/SECURITY.md` still lists medium findings including:

- **N4:** approval is still partly enforced in JavaScript and the WebView bridge exposes
  powerful commands.
- **N5:** task risk classification partly relies on model declarations and English labels.
- **M1:** untrusted screen, notification, file and connector content can reach turns with
  tools available.

These must be reviewed and reduced before broad, unattended control is enabled. The
native notification approval path is useful, but it does not close every WebView trust
boundary.

## Acceptance order

1. CI builds the pinned Android debug APK.
2. Unit tests and static checks pass with the upstream dependency lockfile.
3. Port the exact-visible-row Instagram flow behind a dedicated native command and
   manual-send boundary.
4. Verify attachments, permissions, wake word and operator behavior on a physical phone.
5. Verify PC and TV separately; do not infer success from a phone-only build.
6. Review app identity and update/signing compatibility before any production switch.


## Full access implementation map (source review)

The pinned Android source already has a health endpoint, so the first implementation
should build on it rather than invent a second permission framework.

| User-facing control | Existing native source | UI action / limitation |
|---|---|---|
| Microphone | Runtime RECORD_AUDIO permission; wake-word foreground service | Request at point of use; show granted/denied state. |
| Calendar | READ_CALENDAR + WRITE_CALENDAR | Use the existing calendar permission request; allow the insert-picker fallback when declined. |
| Accessibility | Android AccessibilityService enabled state | Open Android Accessibility Settings; Android requires the user to enable the service there. |
| Notification access | Notification-listener enabled state | Open the system notification-listener settings; this is separate from ordinary notification permission. |
| Notifications | POST_NOTIFICATIONS / NotificationManagerCompat | Request the runtime notification permission on supported Android versions. |
| Camera | CAMERA runtime permission | Request only when a camera feature is used. |
| Contacts | READ_CONTACTS | Request only for contact lookup features. |
| SMS / calls | SEND_SMS and CALL_PHONE | Keep separate and feature-scoped; never bundle them into a blanket grant. |
| Overlay | SYSTEM_ALERT_WINDOW | Open the Android special-access screen; user enables it manually. |
| Battery/background | Battery exemption and background-restricted status | Show status and explain the Android settings route; do not claim a guarantee of background execution. |

The current native `health_status` response reports microphone, calendar,
accessibility, notification-listener access and notification permission, plus battery
exemption and background restriction. It does **not** yet report every manifest
permission above. Therefore the Full access screen must distinguish **Granted**,
**Needs system approval**, **Not requested**, and **Not applicable**; it must not
pretend an unreported permission is granted.

### UI integration decision

- Add a dedicated **Full access** destination in the mobile Settings index.
- Reuse the existing native permission request / Android Settings bridge methods.
- Refresh `health_status` when returning from Android Settings so the status reflects
  the actual OS state.
- Group permissions by capability and explain why each is needed.
- Do not add an "enable everything" action. Android special permissions require
  individual user action, and optional permissions must remain optional.
- Keep the existing **Check my setup** diagnostic page; Full access is a separate,
  user-directed permission manager, not a duplicate health dashboard.

### Port order

1. Expand the native health snapshot only for permissions that the app actually uses.
2. Add typed platform bridge methods for any missing settings destinations.
3. Add the Full access Settings page and wire each row to its exact native action.
4. Add tests for status mapping, denied permissions, and returning from system settings.
5. Verify on a physical Android device before advertising any permission as working.
