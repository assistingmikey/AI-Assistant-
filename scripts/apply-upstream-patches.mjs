import fs from "node:fs";
import path from "node:path";

const root = path.resolve("upstream/jarvis/jarvis-studio-gui/src");
const settingsPath = path.join(root, "components/Settings.jsx");
const componentPath = path.join(root, "components/FullAccess.jsx");
fs.copyFileSync("patches/full-access/FullAccess.jsx", componentPath);
fs.copyFileSync("patches/personalization/AboutYou.jsx", path.join(root, "components/AboutYou.jsx"));
fs.copyFileSync("patches/personalization/profile.ts", path.join(root, "brain/memory/profile.ts"));
let settings = fs.readFileSync(settingsPath, "utf8");

const importAnchor = 'import SetupCheck from "./SetupCheck";';
if (!settings.includes('import FullAccess from "./FullAccess";')) {
  if (!settings.includes(importAnchor)) throw new Error("Full access patch: Settings import anchor changed.");
  settings = settings.replace(importAnchor, importAnchor + '\nimport FullAccess from "./FullAccess";');
}

const sectionAnchor = '["", ["voice", "keys", "models", "linked", "interface", "about", "doctor"]],';
const sectionReplacement = '["", ["voice", "keys", "models", "linked", "interface", "about", "doctor", "full-access"]],';
if (settings.includes(sectionAnchor)) settings = settings.replace(sectionAnchor, sectionReplacement);
else if (!settings.includes(sectionReplacement)) throw new Error("Full access patch: mobile section anchor changed.");

const pageAnchor = '      // One tap through everything the phone\'s setup depends on (brain/setupCheck.ts).';
const pageBlock = `      IS_MOBILE && {
        id: "full-access",
        title: "Full access",
        icon: "shield",
        desc: "Review Android permissions and choose what JARVIS may access.",
        words: "full access permissions microphone calendar accessibility notifications camera contacts sms calls battery",
        value: "",
        tone: null,
        body: <FullAccess onNavigate={setPage} />,
      },
`;
if (!settings.includes('id: "full-access"')) {
  if (!settings.includes(pageAnchor)) throw new Error("Full access patch: page insertion anchor changed.");
  settings = settings.replace(pageAnchor, pageBlock + pageAnchor);
}

fs.writeFileSync(settingsPath, settings);
console.log("Applied Full access Settings patch.");
const androidMain = path.resolve("upstream/jarvis/jarvis-studio-gui/src-tauri/gen/android/app/src/main");
const launcherSource = path.join(androidMain, "java/com/jarvis/app/HomeActivity.kt");
fs.mkdirSync(path.dirname(launcherSource), { recursive: true });
fs.copyFileSync("patches/launcher/HomeActivity.kt", launcherSource);

const manifestPath = path.join(androidMain, "AndroidManifest.xml");
let manifest = fs.readFileSync(manifestPath, "utf8");
const homeActivity = `        <activity
            android:name=".HomeActivity"
            android:label="Home"
            android:exported="true"
            android:theme="@style/Theme.jarvis_studio_gui">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.HOME" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
        </activity>

`;
if (!manifest.includes('android:name=".HomeActivity"')) {
  const providerAnchor = "        <provider";
  if (!manifest.includes(providerAnchor)) throw new Error("Launcher patch: manifest provider anchor changed.");
  manifest = manifest.replace(providerAnchor, homeActivity + providerAnchor);
  fs.writeFileSync(manifestPath, manifest);
}
console.log("Applied native Android HOME launcher patch.");

const gradlePath = path.resolve("upstream/jarvis/jarvis-studio-gui/src-tauri/gen/android/app/build.gradle.kts");
let gradle = fs.readFileSync(gradlePath, "utf8");
const oldApplicationId = 'applicationId = "com.jarvis.app"';
const newApplicationId = 'applicationId = "com.assistingmikey.assistant"';
if (gradle.includes(oldApplicationId)) {
  gradle = gradle.replace(oldApplicationId, newApplicationId);
} else if (!gradle.includes(newApplicationId)) {
  throw new Error("App identity patch: expected Android applicationId was not found.");
}
fs.writeFileSync(gradlePath, gradle);
console.log("Applied standalone application ID: com.assistingmikey.assistant.");


