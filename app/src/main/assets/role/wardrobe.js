// 内置人物单品衣柜：纯数据与校验，不依赖 DOM / three，可在 Node 中直接测试。
// 单品 ID 与原生端 RoleOutfit.kt 保持一致；DB 中只保存规范化后的紧凑键「上衣|下装|鞋」。
export const WARDROBE_SLOTS = Object.freeze(['top', 'bottom', 'shoes']);

export const DEFAULT_OUTFIT = Object.freeze({
  top: 'top-cream',
  bottom: 'bottom-slate',
  shoes: 'shoes-cocoa',
});

// tint / trim 为 sRGB 十六进制色值；tint 为 null 表示沿用模型原始颜色。
// stripe 控制上衣下摆双线滚边强度（0 关闭）。整件衣服共享同一份材质，不改网格。
export const WARDROBE = Object.freeze({
  top: Object.freeze([
    Object.freeze({id: 'top-cream', tint: 0xe8cfcb, trim: 0x938280, stripe: .37}),
    Object.freeze({id: 'top-sailor', tint: 0x9fbfe4, trim: 0xf7f8ff, stripe: .5}),
    Object.freeze({id: 'top-ink', tint: 0x5a526e, trim: 0xd9cfe6, stripe: .32}),
  ]),
  bottom: Object.freeze([
    Object.freeze({id: 'bottom-slate', tint: null}),
    Object.freeze({id: 'bottom-plum', tint: 0xd8b4e6}),
  ]),
  shoes: Object.freeze([
    Object.freeze({id: 'shoes-cocoa', tint: null}),
    Object.freeze({id: 'shoes-ivory', tint: 0xf2e4d4}),
  ]),
});

export function findItem(slot, id) {
  return WARDROBE[slot]?.find(item => item.id === id) || null;
}

export function defaultOutfitKey() {
  return WARDROBE_SLOTS.map(slot => DEFAULT_OUTFIT[slot]).join('|');
}

/** 把紧凑键解析为各槽位的单品对象；未知、缺失或超长输入回退默认单品。 */
export function parseOutfit(input) {
  const text = typeof input === 'string' && input.length <= 120 ? input : '';
  const parts = text ? text.split('|') : [];
  const outfit = {};
  for (const slot of WARDROBE_SLOTS) {
    outfit[slot] = parts.find(part => findItem(slot, part)) || DEFAULT_OUTFIT[slot];
  }
  return outfit;
}

/** 把键或槽位对象规范化为固定顺序的紧凑键，供持久化与原生端比较。 */
export function sanitizeOutfit(input) {
  const outfit = typeof input === 'object' && input !== null ? input : parseOutfit(input);
  return WARDROBE_SLOTS.map(slot => findItem(slot, outfit[slot])?.id || DEFAULT_OUTFIT[slot]).join('|');
}

/** 只接受已规范化的合法键：原生入口不做静默修正，避免把脏数据当预览保存。 */
export function isCanonicalOutfit(key) {
  return typeof key === 'string' && sanitizeOutfit(key) === key;
}
