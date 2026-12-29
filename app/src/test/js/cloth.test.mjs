import test from 'node:test';
import assert from 'node:assert/strict';
import {
  CLOTH, TEAR, clampStretch, stepSpring,
  stretchRatio, accumulateStrain, tearReady, tearContains,
} from '../../main/assets/role/cloth.js';

test('未超过上限的位移原样保留，非法输入归零', () => {
  assert.deepEqual(clampStretch({x: .05, y: -.02, z: .01}), {x: .05, y: -.02, z: .01});
  assert.deepEqual(clampStretch({x: .3, y: 0, z: 0}, .11), {x: .11, y: 0, z: 0});
  assert.deepEqual(clampStretch(null), {x: 0, y: 0, z: 0});
  assert.deepEqual(clampStretch({x: NaN, y: .02, z: .01}), {x: 0, y: .02, z: .01});
});

test('超过上限时只缩短长度，不改变方向', () => {
  const delta = {x: .3, y: .0, z: .4}; // 长度 0.5
  const limited = clampStretch(delta);
  assert.ok(Math.abs(Math.hypot(limited.x, limited.y, limited.z) - CLOTH.MAX_STRETCH) < 1e-9);
  assert.ok(Math.abs(limited.x / limited.z - delta.x / delta.z) < 1e-9);
});

test('松手后阻尼弹簧回到静止，不放大位移', () => {
  const offset = {x: .1, y: 0, z: 0};
  const velocity = {x: 0, y: 0, z: 0};
  let rested = false;
  for (let i = 0; i < 180 && !rested; i++) {
    rested = stepSpring(offset, velocity, 1 / 60);
    assert.ok(Math.abs(offset.x) <= CLOTH.MAX_STRETCH * 1.25, '回弹不应超过初值的 25%');
  }
  assert.equal(rested, true);
  assert.ok(Math.abs(offset.x) <= CLOTH.REST_EPSILON * 8);
});

test('大 dt 被切成固定子步，不会发散；非正 dt 不推进', () => {
  const offset = {x: .08, y: .02, z: 0};
  const velocity = {x: 0, y: 0, z: 0};
  let rested = false;
  for (let i = 0; i < 120 && !rested; i++) rested = stepSpring(offset, velocity, 5);
  assert.equal(rested, true);
  assert.ok(Number.isFinite(offset.x) && Number.isFinite(velocity.x));

  const frozen = {x: .08, y: 0, z: 0};
  const still = {x: 0, y: 0, z: 0};
  assert.equal(stepSpring(frozen, still, 0), false);
  assert.equal(stepSpring(frozen, still, -1), false);
  assert.deepEqual(frozen, {x: .08, y: 0, z: 0});
});

test('拉伸比例按最大拉伸归一化并限制在 0..1', () => {
  assert.equal(stretchRatio({x: 0, y: 0, z: 0}), 0);
  assert.ok(Math.abs(stretchRatio({x: CLOTH.MAX_STRETCH * .5, y: 0, z: 0}) - .5) < 1e-9);
  assert.equal(stretchRatio({x: 5, y: 0, z: 0}), 1);
  assert.equal(stretchRatio(null), 0);
});

test('只有持续超过阈值才累计破损进度，短暂越界会回落', () => {
  let progress = 0;
  for (let i = 0; i < 30; i++) progress = accumulateStrain(progress, 1, 1 / 60);
  assert.ok(Math.abs(progress - .5) < 1e-6);
  // 阈值以下按一半速度回落，不会被一次瞬时拉动凑够停留时间。
  progress = accumulateStrain(progress, .5, .1);
  assert.ok(Math.abs(progress - .475) < 1e-6);
  // 单帧 dt 上限 0.05 秒。
  assert.equal(accumulateStrain(0, 1, 5), .05);
  assert.equal(accumulateStrain(0, 1, 0), 0);
});

test('进度达到停留时间才触发一处破口', () => {
  assert.equal(tearReady(TEAR.DWELL - .01), false);
  assert.equal(tearReady(TEAR.DWELL), true);
});

test('拾取判定与破口椭圆一致：中心在破口内，两端与侧边在外', () => {
  const tear = {
    center: {x: 0, y: 0, z: 0},
    direction: {x: 1, y: 0, z: 0},
    length: .2,
    width: .03,
  };
  assert.equal(tearContains(tear, {x: 0, y: 0, z: 0}), true);
  assert.equal(tearContains(tear, {x: .05, y: .005, z: 0}), true);
  // 两端收窄：轴线上仍到尖端，偏离轴线或越过端点则不在破口内。
  assert.equal(tearContains(tear, {x: .099, y: 0, z: 0}), true);
  assert.equal(tearContains(tear, {x: .09, y: .02, z: 0}), false);
  assert.equal(tearContains(tear, {x: .1, y: 0, z: 0}), false);
  assert.equal(tearContains(tear, {x: 0, y: .031, z: 0}), false);
  assert.equal(tearContains(tear, {x: .2, y: 0, z: 0}), false);
  // 改方向后只认新轴线。
  assert.equal(tearContains({...tear, direction: {x: 0, y: 1, z: 0}}, {x: .05, y: 0, z: 0}), false);
  assert.equal(tearContains({...tear, direction: {x: 0, y: 1, z: 0}}, {x: 0, y: .05, z: 0}), true);
});
