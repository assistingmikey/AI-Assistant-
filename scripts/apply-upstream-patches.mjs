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
