import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {
  WARDROBE,
  WARDROBE_SLOTS,
  DEFAULT_OUTFIT,
  defaultOutfitKey,
  parseOutfit,
  sanitizeOutfit,
  isCanonicalOutfit,
  findItem,
} from '../../main/assets/role/wardrobe.js';

test('默认穿搭是各槽位的首件单品且键可规范化回来', () => {
  const key = defaultOutfitKey();
  assert.equal(key, 'top-cream|bottom-slate|shoes-cocoa');
  assert.equal(sanitizeOutfit(key), key);
  assert.equal(isCanonicalOutfit(key), true);
  for (const slot of WARDROBE_SLOTS) {
    assert.equal(DEFAULT_OUTFIT[slot], WARDROBE[slot][0].id);
  }
});

test('未知单品、缺槽位和超长输入回退默认', () => {
  assert.equal(sanitizeOutfit('top-sailor'), 'top-sailor|bottom-slate|shoes-cocoa');
  assert.equal(sanitizeOutfit('bogus|bottom-plum'), 'top-cream|bottom-plum|shoes-cocoa');
  assert.equal(sanitizeOutfit('|'.repeat(80)), defaultOutfitKey());
  assert.equal(sanitizeOutfit(null), defaultOutfitKey());
  assert.equal(sanitizeOutfit(42), defaultOutfitKey());
  assert.equal(sanitizeOutfit({top: 'top-ink'}), 'top-ink|bottom-slate|shoes-cocoa');
});

test('槽位顺序和未知值不会被静默当成规范键', () => {
  assert.equal(isCanonicalOutfit('shoes-ivory|bottom-plum|top-sailor'), false);
  assert.equal(isCanonicalOutfit('top-bogus|bottom-slate|shoes-cocoa'), false);
  assert.equal(isCanonicalOutfit(''), false);
  assert.equal(isCanonicalOutfit(null), false);
  assert.equal(isCanonicalOutfit('top-sailor|bottom-plum|shoes-ivory'), true);
});

test('解析结果按槽位给出单品对象，可反复规范化', () => {
  const outfit = parseOutfit('top-ink|bottom-plum|shoes-ivory');
  assert.deepEqual(outfit, {top: 'top-ink', bottom: 'bottom-plum', shoes: 'shoes-ivory'});
  assert.equal(sanitizeOutfit(outfit), 'top-ink|bottom-plum|shoes-ivory');
  const fallback = parseOutfit('bottom-plum');
  assert.deepEqual(fallback, {top: 'top-cream', bottom: 'bottom-plum', shoes: 'shoes-cocoa'});
});

test('每件单品都有唯一 ID，颜色参数在合法范围内', () => {
  const seen = new Set();
  for (const slot of WARDROBE_SLOTS) {
    assert.ok(WARDROBE[slot].length >= 2, `${slot} 至少两件可选`);
    for (const item of WARDROBE[slot]) {
      assert.ok(!seen.has(item.id), `duplicate id ${item.id}`);
      seen.add(item.id);
      assert.equal(findItem(slot, item.id), item);
      assert.equal(findItem(slot === 'top' ? 'bottom' : 'top', item.id), null);
      if (item.tint != null) {
        assert.ok(Number.isInteger(item.tint) && item.tint >= 0 && item.tint <= 0xffffff);
      }
      if (item.trim != null) {
        assert.ok(Number.isInteger(item.trim) && item.trim >= 0 && item.trim <= 0xffffff);
        assert.ok(item.stripe > 0 && item.stripe <= 1);
      }
    }
  }
});

test('单品 ID 与原生端 RoleOutfit.kt 保持一致', () => {
  const source = readFileSync(
    new URL('../../main/java/com/aichat/app/data/rolemodel/RoleOutfit.kt', import.meta.url),
    'utf8',
  );
  const nativeIds = new Set([...source.matchAll(/Item\("([a-z-]+)"/g)].map(match => match[1]));
  const webIds = new Set(WARDROBE_SLOTS.flatMap(slot => WARDROBE[slot].map(item => item.id)));
  assert.deepEqual([...nativeIds].sort(), [...webIds].sort());
});
