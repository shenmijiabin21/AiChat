// 衣物抓取拉伸与回弹的纯逻辑：不依赖 DOM / three，可在 Node 中直接测试。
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

// 局部破损（视觉破口）：持续拉伸达到阈值后在该件衣物材质上写入一处椭圆破口。
// 破口数据保存在衣物绑定姿态坐标（与着色器 varying `shirt` 一致），随骨骼运动贴合衣料。
export const TEAR = Object.freeze({
  MAX: 4,           // 每件衣物同时保留的破口数量（与着色器 uniform 数组长度一致）
  THRESHOLD: .85,   // 位移达到最大拉伸的比例阈值
  DWELL: .45,       // 持续超过阈值多久后形成破口（秒）
  LENGTH: .14,      // 破口沿拉力方向的总长度（模型局部单位）
  WIDTH: .022,      // 破口中心处的半宽
});

/** 当前位移占最大拉伸的比例（0..1），用于判断是否持续受力。 */
export function stretchRatio(offset, max = CLOTH.MAX_STRETCH) {
  const x = Number.isFinite(offset?.x) ? offset.x : 0;
  const y = Number.isFinite(offset?.y) ? offset.y : 0;
  const z = Number.isFinite(offset?.z) ? offset.z : 0;
  const length = Math.hypot(x, y, z);
  if (!Number.isFinite(length) || max <= 0) return 0;
  return Math.min(1, length / max);
}

/** 累计受力时间：只看抓取期间超过阈值的持续时长；低于阈值时缓慢回落。 */
export function accumulateStrain(progress, ratio, dt, threshold = TEAR.THRESHOLD) {
  if (!Number.isFinite(progress) || !Number.isFinite(dt) || dt <= 0) return progress;
  const step = Math.min(dt, .05);
  if (ratio >= threshold) return progress + step;
  return Math.max(0, progress - step * .5);
}

/** 达到停留时长即可形成一次破口；调用方在触发后清零进度，单次抓取只触发一次。 */
export function tearReady(progress, dwell = TEAR.DWELL) {
  return progress >= dwell;
}

/** 点（衣物绑定姿态坐标）是否落在破口椭圆内；拾取时用来跳过透明破口。 */
export function tearContains(tear, point) {
  if (!tear || !point) return false;
  const d = tear.direction;
  const rx = point.x - tear.center.x;
  const ry = point.y - tear.center.y;
  const rz = point.z - tear.center.z;
  const along = rx * d.x + ry * d.y + rz * d.z;
  const half = (tear.length || 0) * .5;
  if (half <= 0 || Math.abs(along) >= half) return false;
  const lens = 1 - (along / half) ** 2;
  const ax = rx - d.x * along, ay = ry - d.y * along, az = rz - d.z * along;
  return Math.hypot(ax, ay, az) < (tear.width || 0) * lens;
}
