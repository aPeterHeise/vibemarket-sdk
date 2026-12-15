import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import test from "node:test";
import { fileURLToPath } from "node:url";

const read = (file) => readFileSync(file, "utf8").replaceAll("\r\n", "\n");
const blocks = (file, language) => {
  const pattern = new RegExp("^```" + language + "\\n([\\s\\S]*?)^```", "gm");
  const snippets = [...read(file).matchAll(pattern)].map((match) => match[1]);
  assert.ok(snippets.length, `Missing ${language} example in ${file}`);
  return snippets;
};

test("browser examples supply their script and all referenced elements", () => {
  for (const [file, language] of [
    ["README.md", "ts"],
    ["docs/web.md", "js"],
  ]) {
    const [html] = blocks(file, "html");
    const [code] = blocks(file, language);
    assert.ok(html.includes(`type="module" src="./main.${language}"`));
    for (const [, id] of code.matchAll(
      /querySelector(?:<\w+>)?\("#([\w-]+)"\)/g,
    ))
      assert.ok(html.includes(`id="${id}"`), `${file} needs #${id}`);
  }
  const html = read("examples/browser/index.html");
  for (const [, id] of read("examples/browser/main.js").matchAll(
    /(?:bind|el)\("([\w-]+)"/g,
  ))
    assert.ok(html.includes(`id="${id}"`), `Playground needs #${id}`);
});

test("TypeScript snippets compile against the public package exports", (t) => {
  // Keep the files inside the package so Node resolves its self-reference.
  const dir = mkdtempSync("tests/.examples-");
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  const files = [];
  const client = 'declare const sdk: import("vibemarket-sdk").VibeMarket\n';
  const context = {
    "README.md": [""],
    "docs/providers.md": ["", "", ""],
    "docs/web.md": [client],
    "docs/people.md": [
      client,
      "",
      client + "declare const did: string, clubUri: string\n",
    ],
    "docs/features.md": [`
      import { browserLogin } from "vibemarket-sdk/browser"
      declare const auth: Awaited<ReturnType<typeof browserLogin>>
      declare function showReviewLink(url: string): void
      declare function saveCopy(id: string, items: Record<string,string|number>[]): void
      declare function deleteLocalCopy(id: string): Promise<void>
    `],
    "docs/privacy.md": [
      `
      import { vaultScope, type Reviewer } from "vibemarket-sdk"
      import { browserLogin } from "vibemarket-sdk/browser"
      declare const auth: Awaited<ReturnType<typeof browserLogin>>
      declare const showReviewSheet: Reviewer
    `,
    ],
  };
  for (const [file, inputs] of Object.entries(context)) {
    const examples = blocks(file, "ts");
    assert.equal(examples.length, inputs.length, file);
    examples.forEach((code, index) => {
      const path = `${dir}/${file.split("/").pop()}-${index}.ts`;
      writeFileSync(path, inputs[index] + code);
      files.push(path);
    });
  }
  execFileSync(
    process.execPath,
    [
      fileURLToPath(
        new URL("./bin/tsc", import.meta.resolve("typescript/package.json")),
      ),
      "--ignoreConfig",
      "--strict",
      "--noEmit",
      "--module",
      "NodeNext",
      "--target",
      "ES2022",
      ...files,
    ],
    { stdio: "inherit" },
  );
});
