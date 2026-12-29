import test from 'node:test';
import assert from 'node:assert/strict';
import {
  GESTURE,
  decideGesture,
  acceptsTap,
  strokeIntensity,
  clampZoom,
  pinchDistance,
  pinchZoom,
  humanoidRole,
  materialKind,
  regionFor,
} from '../../main/assets/role/gesture.js';

test('背景拖动超过阈值才交给镜头', () => {
  assert.equal(decideGesture({hasActor: false, path: 2, elapsedMs: 30, sameTarget: false}), 'pending');
  assert.equal(decideGesture({hasActor: false, path: 9, elapsedMs: 30, sameTarget: false}), 'camera');
});

test('人物上原地按住超过时长进入长按，不会变成抚摸', () => {
  assert.equal(
    decideGesture({hasActor: true, path: 4, elapsedMs: GESTURE.HOLD_MS - 1, sameTarget: true}),
    'pending',
  );
  assert.equal(
    decideGesture({hasActor: true, path: 4, elapsedMs: GESTURE.HOLD_MS, sameTarget: true}),
    'hold',
  );
});

test('累计路径超过阈值进入抚摸，来回拖回原点也不算轻点', () => {
  const decision = decideGesture({hasActor: true, path: 20, elapsedMs: 120, sameTarget: true});
  assert.equal(decision, 'stroke');
  assert.equal(acceptsTap({path: 20, elapsedMs: 120, sameTarget: true}), false);
});

test('移动中目标变化会取消，避免跨角色或跨部位串动作', () => {
  assert.equal(decideGesture({hasActor: true, path: 20, elapsedMs: 100, sameTarget: false}), 'cancel');
  assert.equal(
    decideGesture({hasActor: true, path: 3, elapsedMs: GESTURE.HOLD_MS, sameTarget: false}),
    'cancel',
  );
});

test('轻点要求按下与抬起为同一目标且路径、时长短', () => {
  assert.equal(acceptsTap({path: GESTURE.TAP_SLOP, elapsedMs: GESTURE.TAP_MAX_MS, sameTarget: true}), true);
  assert.equal(acceptsTap({path: GESTURE.TAP_SLOP + 1, elapsedMs: 100, sameTarget: true}), false);
  assert.equal(acceptsTap({path: 3, elapsedMs: GESTURE.TAP_MAX_MS + 1, sameTarget: true}), false);
  assert.equal(acceptsTap({path: 3, elapsedMs: 100, sameTarget: false}), false);
});

test('抚摸强度随路程与速度增加并限制在 0..1', () => {
  const slow = strokeIntensity({path: 40, durationMs: 1000});
  const fast = strokeIntensity({path: 240, durationMs: 400});
  assert.ok(slow > 0 && slow < 1);
  assert.ok(fast > slow);
  assert.equal(strokeIntensity({path: 100000, durationMs: 100000}) <= 1, true);
});

test('双指缩放距离和缩放范围受约束', () => {
  assert.equal(pinchDistance({x: 0, y: 0}, {x: 3, y: 4}), 5);
  assert.equal(pinchZoom(1, 100, 200), GESTURE.ZOOM_MAX);
  assert.equal(pinchZoom(1, 100, 1), GESTURE.ZOOM_MIN);
  assert.equal(pinchZoom(1.2, 100, 50), GESTURE.ZOOM_MIN);
  assert.equal(clampZoom(9), GESTURE.ZOOM_MAX);
});

test('内置模型材质名分别归到头发、脸、衣物和皮肤', () => {
  assert.equal(materialKind('HairBack_00_HAIR', 'Body'), 'hair');
  assert.equal(materialKind('Hair_00_HAIR', 'Hair'), 'hair');
  assert.equal(materialKind('Face_00_SKIN', 'Face'), 'face');
  assert.equal(materialKind('EyeIris_00_EYE', 'Face'), 'face');
  assert.equal(materialKind('Tops_01_CLOTH', 'Body'), 'cloth');
  assert.equal(materialKind('Bottoms_01_CLOTH', 'Body'), 'cloth');
  assert.equal(materialKind('Body_00_SKIN', 'Body'), 'skin');
  assert.equal(materialKind('Mat_1', 'Accessory'), 'other');
});

test('人形骨骼名归到对应部位和左右侧', () => {
  assert.deepEqual(humanoidRole('head'), {part: 'head', side: 'center'});
  assert.deepEqual(humanoidRole('leftHand'), {part: 'hand', side: 'left'});
  assert.deepEqual(humanoidRole('rightThumbDistal'), {part: 'hand', side: 'right'});
  assert.deepEqual(humanoidRole('leftLowerArm'), {part: 'arm', side: 'left'});
  assert.deepEqual(humanoidRole('rightUpperLeg'), {part: 'leg', side: 'right'});
  assert.deepEqual(humanoidRole('chest'), {part: 'body', side: 'center'});
});

test('衣物在手臂上归为袖口，皮肤在手和腿上归为对应部位', () => {
  assert.deepEqual(regionFor('cloth', {part: 'arm', side: 'left'}, 'right'), {region: 'sleeve', side: 'left'});
  assert.deepEqual(regionFor('cloth', {part: 'body', side: 'center'}, 'left'), {region: 'body', side: 'left'});
  assert.deepEqual(regionFor('skin', {part: 'hand', side: 'right'}, 'left'), {region: 'hand', side: 'right'});
  assert.deepEqual(regionFor('skin', {part: 'leg', side: 'left'}, 'right'), {region: 'leg', side: 'left'});
  assert.deepEqual(regionFor('hair', null, 'left'), {region: 'hair', side: 'left'});
  assert.deepEqual(regionFor('face', null, 'right'), {region: 'face', side: 'right'});
  assert.deepEqual(regionFor('other', null, 'left'), {region: 'body', side: 'left'});
});
