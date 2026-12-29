// 3D 手势判别的纯逻辑：不依赖 DOM / three，可在 Node 中直接测试。
// 阈值单位：路径和位移为 CSS 像素，时间为毫秒。真机可再调整。
export const GESTURE = Object.freeze({
  TAP_SLOP: 14,
  TAP_MAX_MS: 380,
  HOLD_MS: 450,
  STROKE_MIN_PATH: 48,
  STROKE_MIN_MS: 140,
  BACKGROUND_SLOP: 6,
  ZOOM_MIN: 0.75,
  ZOOM_MAX: 1.6,
});

const clamp = (value, low, high) => Math.min(high, Math.max(low, value));

/**
 * 单指手势在移动过程中的判别：
 * - 按下点在空白处：拖动超过阈值后交给镜头；
 * - 按下点在人物上：沿累计路径变长后进入抚摸；原地按够时长进入长按；
 * - 移动过程中目标发生变化时取消，不把动作串到别的角色或部位。
 */
export function decideGesture({hasActor, path, elapsedMs, sameTarget}) {
  if (!hasActor) return path > GESTURE.BACKGROUND_SLOP ? 'camera' : 'pending';
  if (path > GESTURE.TAP_SLOP) return sameTarget ? 'stroke' : 'cancel';
  if (elapsedMs >= GESTURE.HOLD_MS) return sameTarget ? 'hold' : 'cancel';
  return 'pending';
}

/** 抬手时是否构成轻点：按下与抬起为同一目标，累计路径短且时长受限。 */
export function acceptsTap({path, elapsedMs, sameTarget}) {
  return !!sameTarget && path <= GESTURE.TAP_SLOP && elapsedMs <= GESTURE.TAP_MAX_MS;
}

/** 抚摸强度 0..1：路程越长、匀速移动越快越明显，用于本地动作和后续互动事件。 */
export function strokeIntensity({path, durationMs}) {
  const duration = Math.max(1, durationMs);
  const travel = clamp(path / (GESTURE.STROKE_MIN_PATH * 4), 0, 1);
  const speed = clamp((path / duration - 0.08) / 0.55, 0, 1);
  return clamp(0.18 + 0.5 * travel + 0.32 * speed, 0, 1);
}

export function clampZoom(zoom) {
  return clamp(zoom, GESTURE.ZOOM_MIN, GESTURE.ZOOM_MAX);
}

export function pinchDistance(a, b) {
  return Math.hypot(a.x - b.x, a.y - b.y);
}

export function pinchZoom(baseZoom, baseDistance, distance) {
  const base = Math.max(1, baseDistance);
  return clampZoom(baseZoom * (distance / base));
}

// ---- 部位识别规则（纯字符串映射，便于单测） ----

/** 把 VRM 人形骨骼名归到 头/脸/手/臂/腿/身体，并记录左右侧。 */
export function humanoidRole(name) {
  if (name === 'jaw') return {part: 'face', side: 'center'};
  if (name === 'head') return {part: 'head', side: 'center'};
  if (name === 'neck') return {part: 'neck', side: 'center'};
  if (name.endsWith('Eye')) return {part: 'face', side: name.startsWith('left') ? 'left' : 'right'};
  const side = name.startsWith('left') ? 'left' : name.startsWith('right') ? 'right' : 'center';
  if (/Hand|Thumb|Index|Middle|Ring|Little/.test(name)) return {part: 'hand', side};
  if (/LowerArm|UpperArm|Shoulder/.test(name)) return {part: 'arm', side};
  if (/UpperLeg|LowerLeg|Foot|Toes/.test(name)) return {part: 'leg', side};
  return {part: 'body', side: 'center'};
}

/** 材质名优先区分头发、脸和衣物；其余交给蒙皮权重的骨骼部位。 */
export function materialKind(materialName = '', meshName = '') {
  const text = (materialName + ' ' + meshName).toLowerCase();
  if (/hair/.test(text)) return 'hair';
  if (/face|eye|brow|mouth|lash/.test(text)) return 'face';
  if (/cloth|tops|bottoms|shoes|shoe|dress|skirt|sock|uniform|jacket|shirt|pants/.test(text)) return 'cloth';
  if (/skin|body/.test(text)) return 'skin';
  return 'other';
}

/** 结合材质类别和蒙皮主要骨骼，得到最终的部位与侧向。 */
export function regionFor(kind, bone, fallbackSide = 'right') {
  if (kind === 'hair') return {region: 'hair', side: fallbackSide};
  if (kind === 'face') return {region: 'face', side: fallbackSide};
  const side = bone && bone.side !== 'center' ? bone.side : fallbackSide;
  if (kind === 'cloth') {
    if (bone?.part === 'hand' || bone?.part === 'arm') return {region: 'sleeve', side};
    if (bone?.part === 'leg') return {region: 'leg', side};
    return {region: 'body', side: fallbackSide};
  }
  if (bone?.part === 'hand') return {region: 'hand', side};
  if (bone?.part === 'arm') return {region: 'arm', side};
  if (bone?.part === 'head' || bone?.part === 'neck' || bone?.part === 'face') return {region: 'head', side};
  if (bone?.part === 'leg') return {region: 'leg', side};
  return {region: 'body', side: fallbackSide};
}
