// The single settings store: owns `live` (the mutable tree consumers read
// every frame), the sparse overrides, the weather layer and change
// notification. See docs/how-it-works.md for the layering model.

import {
  defaults as buildDefaults,
  nodeAt,
  validate as validateNode,
  walk,
  type AnyNode,
  type SettingPath,
} from "./schema";
import { definition, type SectionId, type SettingsValues } from "./definition";
import { getWeatherPreset, type WeatherPresetId } from "../weather";

export interface Change {
  path: SettingPath;
  prev: unknown;
  next: unknown;
  effect?: string;
}

export type ChangeListener = (batch: readonly Change[]) => void;

function keyOf(path: SettingPath): string {
  return path.join(".");
}

function isContainer(value: unknown): value is Record<string | number, unknown> {
  return value !== null && typeof value === "object";
}

function readAt(root: unknown, path: SettingPath): unknown {
  let value = root;
  for (const segment of path) {
    if (!isContainer(value)) return undefined;
    value = value[segment];
  }
  return value;
}

function writeAt(root: unknown, path: SettingPath, value: unknown): void {
  let target: unknown = root;
  for (const segment of path.slice(0, -1)) {
    if (!isContainer(target)) return;
    target = target[segment];
  }
  if (isContainer(target)) {
    (target as Record<string | number, unknown>)[path[path.length - 1]] = value;
  }
}

// Mutates `target` in place to match `source`, preserving object/array
// identity (arrays are resized via `.length`, not replaced).
function copyInto(target: unknown, source: unknown): void {
  if (Array.isArray(target) && Array.isArray(source)) {
    target.length = source.length;
    for (let i = 0; i < source.length; i += 1) {
      const s = source[i];
      const t = target[i];
      if (isContainer(t) && isContainer(s) && Array.isArray(t) === Array.isArray(s)) {
        copyInto(t, s);
      } else {
        target[i] = structuredClone(s);
      }
    }
    return;
  }
  if (isContainer(target) && isContainer(source) && !Array.isArray(target) && !Array.isArray(source)) {
    for (const key of Object.keys(source)) {
      const s = source[key];
      const t = target[key];
      if (isContainer(t) && isContainer(s) && Array.isArray(t) === Array.isArray(s)) {
        copyInto(t, s);
      } else {
        target[key] = structuredClone(s);
      }
    }
  }
}

/** The effect tag of the nearest ancestor (including the leaf itself) that declares one. */
function inheritedEffect(root: AnyNode, path: SettingPath): string | undefined {
  for (let i = path.length; i >= 0; i -= 1) {
    const node = nodeAt(root, path.slice(0, i));
    if (node?.effect !== undefined) return node.effect;
  }
  return undefined;
}

/** Returns the collection's own path if `path` runs through a collection node, else undefined. */
function collectionRootOf(root: AnyNode, path: SettingPath): SettingPath | undefined {
  let node: AnyNode = root;
  for (let i = 0; i < path.length; i += 1) {
    if (node.kind === "collection") return path.slice(0, i);
    const next = nodeAt(root, path.slice(0, i + 1));
    if (!next) return undefined;
    node = next;
  }
  return undefined;
}

function weatherSparseSections(id: WeatherPresetId): Partial<Record<SectionId, unknown>> {
  const preset = getWeatherPreset(id);
  // WeatherConfigValues keys are already section ids (koi, pond-bed, water).
  return preset.config as unknown as Partial<Record<SectionId, unknown>>;
}

/** Every leaf path a weather preset can own (same shape for every preset). */
function weatherOwnedLeafPaths(root: AnyNode): SettingPath[] {
  const sample = weatherSparseSections("sunny");
  const paths: SettingPath[] = [];
  const visit = (value: unknown, path: SettingPath): void => {
    if (isContainer(value) && !Array.isArray(value) && nodeAt(root, path)?.kind === "group") {
      for (const key of Object.keys(value)) visit(value[key], [...path, key]);
    } else {
      paths.push(path);
    }
  };
  for (const section of Object.keys(sample) as SectionId[]) {
    visit(sample[section], [section]);
  }
  return paths;
}

export class SettingsStore {
  public readonly live: SettingsValues;

  private readonly overrides = new Map<string, unknown>();
  private weatherId: WeatherPresetId = "sunny";
  private rain = false;
  private readonly listeners = new Set<ChangeListener>();
  private readonly weatherOwned: SettingPath[];
  private readonly sectionEffectTags = new Map<SectionId, Set<string>>();

  public constructor() {
    this.live = buildDefaults(definition) as SettingsValues;
    this.weatherOwned = weatherOwnedLeafPaths(definition);
    for (const id of Object.keys(definition.children) as SectionId[]) {
      const tags = new Set<string>();
      walk(definition.children[id], (node) => {
        if (node.effect) tags.add(node.effect);
      });
      this.sectionEffectTags.set(id, tags);
    }
    this.recomputeAll();
  }

  // ---- reads -------------------------------------------------------

  public get(path: SettingPath): unknown {
    return readAt(this.live, path);
  }

  public meta(): { weather: WeatherPresetId; rain: boolean } {
    return { weather: this.weatherId, rain: this.rain };
  }

  // ---- subscriptions -------------------------------------------------

  public subscribe(listener: ChangeListener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private notify(batch: Change[]): void {
    if (batch.length === 0) return;
    for (const listener of this.listeners) listener(batch);
  }

  // ---- effective-value computation ------------------------------------

  /** Recomputes one section fully (defaults ⊕ weather ⊕ overrides) into `live`, in place. */
  private recomputeSection(id: SectionId): void {
    const sectionDefaults = readAt(buildDefaults(definition), [id]);
    const next = structuredClone(sectionDefaults);
    const weather = weatherSparseSections(this.weatherId);
    const weatherSection = (weather as Record<string, unknown>)[id];
    if (weatherSection !== undefined) copyInto(next, weatherSection);
    // Apply sparse overrides that live under this section, from shallowest to
    // deepest so a collection override (e.g. "tiny-fish-schools") wins over
    // any (impossible, but defensive) shorter prefix.
    const prefix = `${id}`;
    for (const [key, value] of this.overrides) {
      if (key !== prefix && !key.startsWith(`${prefix}.`)) continue;
      const relative = key === prefix ? [] : key.slice(prefix.length + 1).split(".");
      const path = relative.map((segment) => (/^\d+$/.test(segment) ? Number(segment) : segment));
      if (path.length === 0) {
        copyInto(next, value);
      } else {
        writeAt(next, path, structuredClone(value));
      }
    }
    copyInto((this.live as Record<string, unknown>)[id], next);
  }

  private recomputeAll(): void {
    for (const id of Object.keys(definition.children) as SectionId[]) this.recomputeSection(id);
  }

  // ---- writes ----------------------------------------------------------

  public set(path: SettingPath, rawValue: unknown): void {
    const node = nodeAt(definition, path);
    if (!node) return;
    const value = validateNode(node, rawValue, definition, this.live);
    if (value === undefined) return;

    const prev = structuredClone(this.get(path));
    const current = this.get(path);
    if (Array.isArray(current) && Array.isArray(value)) copyInto(current, value);
    else writeAt(this.live, path, structuredClone(value));

    const collectionRoot = collectionRootOf(definition, path);
    if (collectionRoot) {
      this.overrides.set(keyOf(collectionRoot), structuredClone(this.get(collectionRoot)));
    } else {
      // Clone so in-place recomputes of `live` can't mutate the stored override
      // for array values like rgb/range.
      this.overrides.set(keyOf(path), structuredClone(value));
    }

    this.growCollectionsFor(path, value);
    this.notify([{ path, prev, next: value, effect: inheritedEffect(definition, path) }]);
  }

  // Grows collections counted by this field (the count setting's own effect
  // tag already refreshes the pond).
  private growCollectionsFor(countPath: SettingPath, value: unknown): void {
    if (typeof value !== "number") return;
    for (const id of Object.keys(definition.children) as SectionId[]) {
      const node = definition.children[id];
      if (node.kind !== "collection") continue;
      if (keyOf(node.countFrom) !== keyOf(countPath)) continue;
      const array = (this.live as Record<string, unknown>)[id];
      if (!Array.isArray(array)) continue;
      const requested = Math.max(0, Math.round(value));
      const max = node.max ?? 64;
      const target = Math.min(requested, max);
      const previousLength = array.length;
      while (array.length < target) array.push(node.create(this.live));
      if (array.length !== previousLength || this.overrides.has(id)) {
        this.overrides.set(id, structuredClone(array));
      }
    }
  }

  // ---- bulk operations (fire every relevant effect tag) -----------------

  private fullRefresh(sections: readonly SectionId[]): void {
    const before = new Map(sections.map((id) => [id, structuredClone((this.live as Record<string, unknown>)[id])]));
    for (const id of sections) this.recomputeSection(id);
    const tags = new Set<string>();
    for (const id of sections) {
      for (const tag of this.sectionEffectTags.get(id) ?? []) {
        // Bulk operations replace the whole section; a full tiny-fish respawn
        // already covers repositioning, so the drag-only "shift" tag is
        // redundant here.
        if (tag === "tiny-fish:shift") continue;
        tags.add(tag);
      }
    }
    const changes: Change[] = [...tags].map((effect) => {
      const id = sections.find((sectionId) => this.sectionEffectTags.get(sectionId)?.has(effect)) ?? sections[0];
      return { path: [id], prev: before.get(id), next: (this.live as Record<string, unknown>)[id], effect };
    });
    this.notify(changes);
  }

  public setWeather(id: WeatherPresetId): void {
    for (const path of this.weatherOwned) this.overrides.delete(keyOf(path));
    this.weatherId = id;
    this.rain = getWeatherPreset(id).rainStrength > 0;
    this.fullRefresh(["koi", "pond-bed", "water"]);
  }

  public setRain(on: boolean): void {
    this.rain = on;
    this.notify([{ path: ["__rain__"], prev: !on, next: on, effect: "rain" }]);
  }
}

export const settings = new SettingsStore();
