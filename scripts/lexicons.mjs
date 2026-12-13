import { writeFileSync } from "node:fs";
const ns = "de.pheise.vibemarket.";
const str = { type: "string", minLength: 1, maxLength: 300 };
const time = { type: "string", format: "datetime" };
const uri = { type: "string", format: "at-uri" };
const activities = {
  dating: { introduction: str, interest: str },
  meetup: { title: str, startsAt: time },
  music: { artist: str, track: str },
  gaming: { game: str, mode: str },
  learning: { topic: str, minutes: { type: "integer", minimum: 1 } },
  secondhand: {
    item: str,
    condition: str,
    euroCents: {
      type: "integer",
      minimum: 0,
      maximum: 2147483647,
      description: "Asking price in euro cents. Zero means free.",
    },
  },
  photography: { theme: str, prompt: str },
  football: { team: str, competition: str },
};
const fields = {
  community: {
    name: str,
    category: {
      ...str,
      enum: ["running", ...Object.keys(activities)],
    },
  },
  membership: { community: uri },
  friend: { subject: { type: "string", format: "did" } },
  ...activities,
};
function write(name, main) {
  writeFileSync(
    "lexicons/" + name + ".json",
    JSON.stringify({ lexicon: 1, id: ns + name, defs: { main } }, null, 2) +
      "\n",
  );
}
for (const [name, props] of Object.entries(fields)) {
  const properties = { ...props, createdAt: time };
  write(name, {
    type: "record",
    key: "tid",
    record: { type: "object", required: Object.keys(properties), properties },
  });
}
write("personal", {
  type: "space",
  title: "VibeMarket personal library",
  key: "literal:self",
  collections: [
    "space.for-my.activity",
    ...Object.keys(fields)
      .filter((k) => !["community", "membership"].includes(k))
      .map((k) => ns + k),
  ],
});
write("board", {
  type: "space",
  title: "Public group board",
  key: "literal:self",
  collections: [
    "space.for-my.activity",
    ...[
      "meetup",
      "music",
      "gaming",
      "learning",
      "secondhand",
      "photography",
      "football",
    ].map((k) => ns + k),
  ],
});
for (const kind of ["running", "friend", ...Object.keys(activities)]) {
  write("vault." + kind, {
    type: "space",
    title: "VibeMarket · " + kind,
    key: "literal:self",
    collections: [kind === "running" ? "space.for-my.activity" : ns + kind],
  });
}
