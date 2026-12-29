import test from 'node:test';
import assert from 'node:assert/strict';
import {CLOTH, clampStretch, stepSpring} from '../../main/assets/role/cloth.js';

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
