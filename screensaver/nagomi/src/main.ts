// Entry point. Older Android TV WebViews (before Chrome 98, e.g. the emulator's) lack
// structuredClone; the settings store only clones plain data, so a JSON copy is enough there.
// Set up before the pond loads, which is why the pond is imported here rather than statically.
if (typeof globalThis.structuredClone !== "function") {
  globalThis.structuredClone = <T>(value: T): T =>
    value === undefined ? value : (JSON.parse(JSON.stringify(value)) as T);
}
void import("./tv-main");
