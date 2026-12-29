// 袖口抓取拉伸与回弹的纯逻辑：不依赖 DOM / three，可在 Node 中直接测试。
// 长度单位为内置模型网格的局部单位（约等于 VRM 的米），时间单位为秒。
export const CLOTH = Object.freeze({
  RADIUS: .15,          // 抓取影响半径：锚点处位移最大，向外平滑衰减到 0
  MAX_STRETCH: .11,     // 单次抓取允许的最大位移，超过后不再拉长
  SPRING: 90,           // 回弹刚度（1/s²）
  DAMPING: 14,          // 回弹阻尼（1/s），约 0.74 阻尼比，轻微回弹后停下
  REST_EPSILON: .0006,  // 位移与速度都低于该阈值时视为完全回弹
  MAX_STEP: 1 / 120,    // 固定子步长，避免大 dt 时积分发散
});

/** 限制拖动位移幅度、保留方向；非法输入按零处理。 */
export function clampStretch(delta, max = CLOTH.MAX_STRETCH) {
  const x = Number.isFinite(delta?.x) ? delta.x : 0;
  const y = Number.isFinite(delta?.y) ? delta.y : 0;
  const z = Number.isFinite(delta?.z) ? delta.z : 0;
  const length = Math.hypot(x, y, z);
  if (length === 0 || length <= max) return {x, y, z};
  const ratio = max / length;
  return {x: x * ratio, y: y * ratio, z: z * ratio};
}

/**
 * 阻尼弹簧回弹一步：offset / velocity 原地更新（两者都需要 x、y、z 数值属性）。
 * 返回 true 表示位移和速度都已低于阈值，调用方应清零并结束回弹。
 */
export function stepSpring(offset, velocity, dt, spring = CLOTH.SPRING, damping = CLOTH.DAMPING) {
  if (!offset || !velocity || !Number.isFinite(dt) || dt <= 0) return false;
  let remaining = Math.min(dt, .05);   // 掉帧或恢复前台时不积压时间
  while (remaining > 0) {
    const h = Math.min(remaining, CLOTH.MAX_STEP);
    remaining -= h;
    for (const axis of ['x', 'y', 'z']) {
      const acceleration = -spring * offset[axis] - damping * velocity[axis];
      velocity[axis] += acceleration * h;
      offset[axis] += velocity[axis] * h;
    }
  }
  const displacement = Math.hypot(offset.x, offset.y, offset.z);
  const speed = Math.hypot(velocity.x, velocity.y, velocity.z);
  return displacement <= CLOTH.REST_EPSILON && speed <= CLOTH.REST_EPSILON * 8;
}
