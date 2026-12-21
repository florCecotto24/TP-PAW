import { readdirSync, readFileSync } from 'node:fs';
import { extname, join } from 'node:path';
import type { Plugin } from 'vite';

const ICONS_CSS = 'bootstrap-icons/font/bootstrap-icons.css';
const SOURCE_EXTENSIONS = new Set(['.ts', '.tsx', '.css']);
const ICON_NAME = /(?<![\w-])bi-[a-z0-9]+(?:-[a-z0-9]+)*/g;
const ICON_RULE = /^\.(bi-[a-z0-9-]+)::before \{[^}]*\}$/gm;

/** A `bi-` name glued to an interpolation or a concatenation: the extractor cannot see the full name. */
export const HIDDEN_ICON_NAME = /bi-[a-z0-9-]*\$\{|['"`]bi-[a-z0-9-]*['"`]\s*\+/;

/** Every source file of the SPA that ships: `.ts`, `.tsx` and `.css`, without the tests. */
export function sourceFiles(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) {
      return sourceFiles(path);
    }
    const shipped = SOURCE_EXTENSIONS.has(extname(entry.name)) && !/\.test\.tsx?$/.test(entry.name);
    return shipped ? [path] : [];
  });
}

/** The `bi-*` names written whole in the SPA's sources. */
export function usedIconNames(srcDir: string): Set<string> {
  const names = new Set<string>();
  for (const file of sourceFiles(srcDir)) {
    for (const match of readFileSync(file, 'utf8').matchAll(ICON_NAME)) {
      names.add(match[0]);
    }
  }
  return names;
}

/** The icon rules of Bootstrap Icons' stylesheet, by icon name. */
export function iconRules(css: string): Map<string, string> {
  return new Map(Array.from(css.matchAll(ICON_RULE), (match) => [match[1], match[0]]));
}

/**
 * Bootstrap Icons' stylesheet with only the given icons: the `@font-face` and the base rule that
 * precede the first icon rule, then each icon's rule. Fails on a name the package does not have.
 */
export function subsetIconsCss(css: string, names: Iterable<string>): string {
  const rules = iconRules(css);
  const firstRule = css.search(ICON_RULE);
  if (firstRule < 0 || rules.size === 0) {
    throw new Error(`${ICONS_CSS}: no icon rules found`);
  }
  const unknown = [...names].filter((name) => !rules.has(name));
  if (unknown.length > 0) {
    throw new Error(`Bootstrap Icons has no ${unknown.sort().join(', ')}`);
  }
  const kept = [...new Set(names)].sort().map((name) => rules.get(name));
  return `${css.slice(0, firstRule)}${kept.join('\n')}\n`;
}

/** Vite build plugin: the imported Bootstrap Icons stylesheet keeps only the icons `srcDir` uses. */
export function bootstrapIconsSubset(srcDir: string): Plugin {
  return {
    name: 'ryden-bootstrap-icons-subset',
    apply: 'build',
    enforce: 'pre',
    transform(code, id) {
      if (!id.split('?')[0].endsWith(ICONS_CSS)) {
        return null;
      }
      return { code: subsetIconsCss(code, usedIconNames(srcDir)), map: null };
    },
  };
}
