import fs from "node:fs";
import path from "node:path";
import { createHash } from "node:crypto";

const [input, output] = process.argv.slice(2);
if (!input || !output || path.resolve(input) === path.resolve(output)) {
    throw new Error("usage: node scripts/mark_naval_cannon_sections.mjs <approved source> <Siegeworks copy>");
}

const plan = JSON.parse(fs.readFileSync(new URL("../src/main/blueprints/naval_cannon.construction.json", import.meta.url)));
const source = fs.readFileSync(input);
if (createHash("sha256").update(source).digest("hex") !== plan.modelSourceSha256) {
    throw new Error("The approved model changed since the construction plan was reviewed");
}
const model = JSON.parse(source);
const sectionByName = new Map();
model.axiomata_sections = plan.stages.map(({ section, cubes }) => {
    for (const name of cubes) {
        if (sectionByName.has(name)) throw new Error(`Duplicate section entry: ${name}`);
        sectionByName.set(name, section);
    }
    return { name: section };
});
model.geckolib_modid = "siegeworks";
for (const element of model.elements) {
    const section = sectionByName.get(element.name);
    if (!section) throw new Error(`No section for ${element.name}`);
    element.axiomata_section = section;
    sectionByName.delete(element.name);
}
if (sectionByName.size) throw new Error(`Unknown cubes: ${[...sectionByName.keys()].join(", ")}`);
fs.writeFileSync(output, JSON.stringify(model, null, 2) + "\n");
