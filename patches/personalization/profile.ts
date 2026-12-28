import { coreCall } from "../core";
import { makeKV, readJson, writeJson } from "./store";

export interface Profile {
  about: string;
  personality: string;
  preferredName?: string;
  addressMode?: "sir" | "name" | "both";
  addressFrequency?: "natural" | "every";
}

export interface ProfileResult {
  ok: boolean;
  summary: string;
  profile: Profile;
}

const KEY = "jarvis.android.profile.v1";
const kv = makeKV();

export const ABOUT_MAX = 2000;
export const PERSONALITY_MAX = 1200;

export const PERSONALITY_PRESETS: readonly { name: string; text: string }[] = [
  { name: "Classic", text: "Calm, precise and discreet, with a dry, light wit when it fits." },
  { name: "Friendly", text: "Warm and casual, like a helpful companion. Keep it relaxed and skip the formality." },
  { name: "Brief", text: "As short as possible. Answer first, no small talk, no pleasantries, no follow-up questions unless something is missing." },
  { name: "Coach", text: "Encouraging and upbeat. Nudge me to follow through on what I said I'd do, and celebrate small wins." },
];

export function loadProfile(): Profile {
  const raw = readJson<Partial<Profile> | null>(kv, KEY, null);
  return {
    about: typeof raw?.about === "string" ? raw.about : "",
    personality: typeof raw?.personality === "string" ? raw.personality : "",
    preferredName: typeof raw?.preferredName === "string" ? raw.preferredName : "",
    addressMode: raw?.addressMode === "name" || raw?.addressMode === "both" ? raw.addressMode : "sir",
    addressFrequency: raw?.addressFrequency === "every" ? "every" : "natural",
  };
}

export function saveProfile(p: Profile): ProfileResult {
  const cleaned = coreCall<{ profile: { about: string; personality: string }; cut: boolean; summary: string }>(
    "memory.profile_clean",
    { about: p.about ?? "", personality: p.personality ?? "" },
  );
  const profile: Profile = {
    ...cleaned.profile,
    preferredName: String(p.preferredName || "").trim().slice(0, 48),
    addressMode: p.addressMode === "name" || p.addressMode === "both" ? p.addressMode : "sir",
    addressFrequency: p.addressFrequency === "every" ? "every" : "natural",
  };
  if (!writeJson(kv, KEY, profile)) {
    return { ok: false, summary: "Couldn't save it: the phone's storage refused.", profile: p };
  }
  return { ok: true, summary: cleaned.summary, profile };
}

export function profilePrompt(isolated: boolean): string {
  const p = loadProfile();
  const base = p.about.trim() || p.personality.trim()
    ? coreCall<string>("memory.profile_prompt", { about: p.about, personality: p.personality }, isolated)
    : "";
  const name = p.preferredName?.trim();
  const address = p.addressMode === "name"
    ? (name ? `Address the user by their preferred name, ${name}.` : "")
    : p.addressMode === "both"
      ? (name ? `Address the user as Sir or ${name}, varying naturally.` : "Address the user as Sir.")
      : "Address the user as Sir.";
  const frequency = p.addressFrequency === "every"
    ? "Include the chosen form of address in every response, while keeping the wording natural."
    : "Use the chosen form of address naturally when it fits; do not force it into every sentence.";
  const addressing = [address, frequency].filter(Boolean).join(" ");
  return [base, addressing].filter(Boolean).join("\n\n");
}
