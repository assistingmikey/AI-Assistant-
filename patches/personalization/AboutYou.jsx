import { useState } from "react";
import { Field, Group, More } from "./Sheet";
import {
  ABOUT_MAX,
  PERSONALITY_MAX,
  PERSONALITY_PRESETS,
  loadProfile,
  saveProfile,
} from "../brain/memory/profile";

function Count({ text, max }) {
  const over = text.length > max;
  return <span className={`ay-count${over ? " is-over" : ""}`} aria-live="polite">{text.length} / {max}</span>;
}

export default function AboutYou() {
  const [saved, setSaved] = useState(loadProfile);
  const [about, setAbout] = useState(saved.about);
  const [personality, setPersonality] = useState(saved.personality);
  const [preferredName, setPreferredName] = useState(saved.preferredName || "");
  const [addressMode, setAddressMode] = useState(saved.addressMode || "sir");
  const [addressFrequency, setAddressFrequency] = useState(saved.addressFrequency || "natural");
  const [status, setStatus] = useState("");
  const dirty =
    about !== saved.about ||
    personality !== saved.personality ||
    preferredName !== (saved.preferredName || "") ||
    addressMode !== (saved.addressMode || "sir") ||
    addressFrequency !== (saved.addressFrequency || "natural");

  const save = () => {
    const res = saveProfile({ about, personality, preferredName, addressMode, addressFrequency });
    setStatus(res.summary);
    if (res.ok) {
      setSaved(res.profile);
      setAbout(res.profile.about);
      setPersonality(res.profile.personality);
      setPreferredName(res.profile.preferredName || "");
      setAddressMode(res.profile.addressMode || "sir");
      setAddressFrequency(res.profile.addressFrequency || "natural");
    }
  };

  return (
    <>
      <Group title="How should I address you?">
        <Field label="Your preferred name" hint="She can use this name when speaking to you. Leave it blank if you prefer not to share a name.">
          <input className="sp-input" value={preferredName} maxLength={48} placeholder="Enter your name" onChange={(e) => setPreferredName(e.target.value)} />
        </Field>
        <Field label="Form of address">
          <select className="sp-input" value={addressMode} onChange={(e) => setAddressMode(e.target.value)}>
            <option value="sir">Sir</option>
            <option value="name">My name</option>
            <option value="both">Both</option>
          </select>
        </Field>
        <Field label="How often should I use it?">
          <select className="sp-input" value={addressFrequency} onChange={(e) => setAddressFrequency(e.target.value)}>
            <option value="natural">Naturally, when it fits</option>
            <option value="every">In every response</option>
          </select>
        </Field>
        <p className="sp-desc">Your choice affects how she speaks to you. It does not change permissions or what actions she can take.</p>
      </Group>
      <Group title="About you">
        <Field label="What JARVIS should know about you" hint="Your interests, work, family, and how you like things done. This is background for your conversations.">
          <textarea className="sp-input ay-text" rows={6} value={about} placeholder="A little background about yourself…" onChange={(e) => setAbout(e.target.value)} />
          <Count text={about} max={ABOUT_MAX} />
        </Field>
      </Group>
      <Group title="Personality">
        <Field label="How JARVIS should come across" hint="Tone and manner. These preferences shape how JARVIS talks, not what it may do.">
          <div className="ay-presets" role="group" aria-label="Start from">
            {PERSONALITY_PRESETS.map((p) => (
              <button key={p.name} type="button" className={`ay-preset${personality === p.text ? " is-on" : ""}`} onClick={() => setPersonality(p.text)}>{p.name}</button>
            ))}
          </div>
          <textarea className="sp-input ay-text" rows={4} value={personality} placeholder="Calm, precise, polite, and lightly witty when it fits." onChange={(e) => setPersonality(e.target.value)} />
          <Count text={personality} max={PERSONALITY_MAX} />
        </Field>
        <div className="sp-field ay-actions">
          <span className="sp-desc" aria-live="polite">{dirty ? "Not saved yet." : status}</span>
          <button type="button" className={`sp-btn${dirty ? " sp-btn--primary" : ""}`} disabled={!dirty} onClick={save}>Save</button>
        </div>
        <div className="sp-field"><More label="Where this goes">Your name and address preferences are stored with your local JARVIS profile and included in its instructions for your conversations. Clear the name to stop using it.</More></div>
      </Group>
    </>
  );
}
