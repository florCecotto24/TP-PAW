// @vitest-environment node
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import {
  HIDDEN_ICON_NAME,
  iconRules,
  sourceFiles,
  subsetIconsCss,
  usedIconNames,
} from './bootstrapIconsSubset';

const srcDir = fileURLToPath(new URL('../src', import.meta.url));
const packageCss = readFileSync(
  createRequire(import.meta.url).resolve('bootstrap-icons/font/bootstrap-icons.css'),
  'utf8',
);

describe('bootstrapIconsSubset', () => {
  it('testEveryIconTheSpaNamesHasABootstrapIconsRule', () => {
    // 1.Arrange / 2.Act
    const used = usedIconNames(srcDir);
    const rules = iconRules(packageCss);

    // 3.Assert
    expect(used.size).toBeGreaterThan(0);
    expect([...used].filter((name) => !rules.has(name))).toEqual([]);
  });

  it('testNoIconNameIsBuiltInAWayTheExtractorCannotRead', () => {
    // 1.Arrange / 2.Act
    const hidden = sourceFiles(srcDir).flatMap((file) =>
      readFileSync(file, 'utf8')
        .split('\n')
        .map((line, index) => ({ line, at: `${relative(srcDir, file)}:${index + 1}` }))
        .filter(({ line }) => HIDDEN_ICON_NAME.test(line))
        .map(({ at }) => at),
    );

    // 3.Assert
    expect(hidden).toEqual([]);
  });

  it('testAHiddenNameIsOneGluedToAnInterpolationOrAConcatenation', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(HIDDEN_ICON_NAME.test('className={`bi bi-${icon}`}')).toBe(true);
    expect(HIDDEN_ICON_NAME.test('className={`bi bi-heart${saved ? "-fill" : ""}`}')).toBe(true);
    expect(HIDDEN_ICON_NAME.test("const name = 'bi-' + icon;")).toBe(true);
    expect(HIDDEN_ICON_NAME.test("className={`bi ${saved ? 'bi-heart-fill' : 'bi-heart'}`}")).toBe(false);
    expect(HIDDEN_ICON_NAME.test('className={`bi ${icon}`}')).toBe(false);
  });

  it('testTheSubsetKeepsTheFontFaceTheBaseRuleAndOnlyTheRequestedIcons', () => {
    // 1.Arrange / 2.Act
    const subset = subsetIconsCss(packageCss, ['bi-heart-fill', 'bi-search', 'bi-search']);

    // 3.Assert
    expect(subset).toContain('@font-face');
    expect(subset).toContain('./fonts/bootstrap-icons.woff2');
    expect(subset).toContain('[class*=" bi-"]::before');
    expect([...iconRules(subset).keys()]).toEqual(['bi-heart-fill', 'bi-search']);
  });

  it('testTheSubsetRejectsAnIconBootstrapIconsDoesNotHave', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(() => subsetIconsCss(packageCss, ['bi-heart', 'bi-not-an-icon'])).toThrow('bi-not-an-icon');
  });
});
