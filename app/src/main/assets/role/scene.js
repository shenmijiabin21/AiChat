import * as T from 'three';
import {GLTFLoader} from './vendor/loaders/GLTFLoader.js';
import {VRMLoaderPlugin, VRMUtils} from './vendor/three-vrm.module.min.js';
import {makeRoom} from './studio.js';
import {preparePortrait, stylePortrait, contactShadow, applyBuiltinOutfit} from './portrait.js';
import {
  GESTURE, decideGesture, acceptsTap, strokeIntensity, pinchDistance, pinchZoom,
  humanoidRole, materialKind, regionFor,
} from './gesture.js';
import {defaultOutfitKey, isCanonicalOutfit} from './wardrobe.js';
import {
  TEAR, accumulateStrain, clampStretch, stepSpring, stretchRatio, tearContains, tearReady,
} from './cloth.js';

const canvas = document.querySelector('canvas');
const notice = document.querySelector('#notice');
const button = document.querySelector('#partner');
const meter = document.querySelector('output');
const failure = document.querySelector('#failure');
const touchDot = document.querySelector('#touch');
const ratio = Math.min(1.5, devicePixelRatio);
const renderer = new T.WebGLRenderer({canvas, antialias:true, alpha:false});
renderer.setPixelRatio(ratio);
const scene = new T.Scene();
const camera = new T.OrthographicCamera(-1, 1, 1, -1, .1, 30);
makeRoom(scene);
let lead, guest, portrait;
// 当前穿搭键：由原生端传入（已保存的或预览中），内置人物加载和替换后都按它应用。
let currentOutfit = defaultOutfitKey();
const shadows = [contactShadow(),contactShadow()];
scene.add(...shadows);
const pointer = new T.Vector2();
const aim = new T.Vector2();
const ray = new T.Raycaster();
const target = new T.Object3D();
scene.add(target);
let time = 0, lastTouch = -10;
let hintTimer;
function hint(text, duration = 3200) {
  clearTimeout(hintTimer);
  notice.textContent = text;
  if (duration) hintTimer = setTimeout(() => notice.textContent = '', duration);
}

let sized = false;
let nativeWidth = 0, nativeHeight = 0;
let viewWidth = 0, viewHeight = 0;
// 空白拖动旋转视角，双指缩放；双击空白恢复默认视角。
let centerY = 1, yaw = 0, tilt = 0, zoom = 1;
const CAMERA_RADIUS = Math.hypot(6, .38);
const BASE_ELEVATION = Math.atan2(.38, 6);
const clamp = (value, low, high) => Math.min(high, Math.max(low, value));
function applyCamera() {
  const elevation = BASE_ELEVATION + tilt;
  camera.position.set(
    Math.sin(yaw) * CAMERA_RADIUS * Math.cos(elevation),
    centerY + CAMERA_RADIUS * Math.sin(elevation),
    Math.cos(yaw) * CAMERA_RADIUS * Math.cos(elevation),
  );
  camera.zoom = zoom;
  camera.lookAt(0, centerY, 0);
  camera.updateProjectionMatrix();
  camera.updateMatrixWorld();
}
function layout() {
  // Never take the size from a percentage-height canvas. WebView can report
  // a zero layout height while a full-sized drawing buffer is still rendering.
  const w = nativeWidth ? Math.round(nativeWidth / devicePixelRatio) : window.innerWidth;
  const h = nativeHeight ? Math.round(nativeHeight / devicePixelRatio) : window.innerHeight;
  sized = w > 0 && h > 0;
  if (!sized) return false;
  viewWidth = w;
  viewHeight = h;
  for (const element of [document.body, canvas]) {
    element.style.width = w + 'px';
    element.style.height = h + 'px';
  }
  const duo = guest?.root.visible;
  lead.root.position.x = duo ? -.40 : 0;
  if (duo) guest.root.position.x = .40;
  shadows[0].position.x = lead.root.position.x;
  shadows[1].position.x = .40;
  shadows[1].visible = !!duo;
  const closeUp = w/h > 1.05;
  const height = Math.max(closeUp ? 1.17 : 2.58, (duo ? 1.84 : 1.05)*h/w);
  camera.top = height/2;
  camera.bottom = -camera.top;
  camera.right = camera.top*w/h;
  camera.left = -camera.right;
  centerY = closeUp ? 1.55 : 1;
  applyCamera();
  renderer.setSize(w, h, false);
  return true;
}

button.onclick = async () => {
  if (!guest) {
    button.disabled = true;
    try {
      guest = await readActor(true, true);
      guest.root.visible = false;
      scene.add(guest.root);
    } catch (error) {
      console.error(error);
      return hint('伙伴加载失败');
    } finally {
      button.disabled = false;
    }
  }
  guest.root.visible = !guest.root.visible;
  button.textContent = guest.root.visible ? '返回单人' : '加入伙伴';
  resume();
};

function follow(e) {
  if (!e.isPrimary) return;
  if (!sized) return;
  pointer.set(e.clientX/viewWidth*2-1, 1-e.clientY/viewHeight*2);
  lastTouch = time;
}

function activeActors() {
  return (guest?.root.visible ? [lead, guest] : [lead]).filter(Boolean);
}

// ---- 部位识别：尽量从蒙皮权重判断命中的骨骼区域，材质名辅助区分头发、脸和衣物 ----

const HUMANOID_BONES = [
  'hips','spine','chest','upperChest','neck','head','leftEye','rightEye','jaw',
  'leftShoulder','leftUpperArm','leftLowerArm','leftHand',
  'rightShoulder','rightUpperArm','rightLowerArm','rightHand',
  'leftThumbMetacarpal','leftThumbProximal','leftThumbDistal',
  'leftIndexProximal','leftIndexIntermediate','leftIndexDistal',
  'leftMiddleProximal','leftMiddleIntermediate','leftMiddleDistal',
  'leftRingProximal','leftRingIntermediate','leftRingDistal',
  'leftLittleProximal','leftLittleIntermediate','leftLittleDistal',
  'rightThumbMetacarpal','rightThumbProximal','rightThumbDistal',
  'rightIndexProximal','rightIndexIntermediate','rightIndexDistal',
  'rightMiddleProximal','rightMiddleIntermediate','rightMiddleDistal',
  'rightRingProximal','rightRingIntermediate','rightRingDistal',
  'rightLittleProximal','rightLittleIntermediate','rightLittleDistal',
  'leftUpperLeg','leftLowerLeg','leftFoot','leftToes',
  'rightUpperLeg','rightLowerLeg','rightFoot','rightToes',
];

function buildSemantics(vrm) {
  const byBone = new Map();
  for (const name of HUMANOID_BONES) {
    const bone = vrm.humanoid.getRawBoneNode(name);
    if (bone) byBone.set(bone, humanoidRole(name));
  }
  // 加载时建立命中表：材质分类固定，骨骼部位按蒙皮权重查询。
  vrm.scene.traverse(node => {
    if (!node.isMesh) return;
    const materials = Array.isArray(node.material) ? node.material : [node.material];
    node.userData.roleMaterials = materials.map(m => materialKind(m?.name, node.name));
    if (node.isSkinnedMesh && node.skeleton?.bones) {
      node.userData.roleBones = node.skeleton.bones.map(bone => byBone.get(bone) || null);
    }
  });
}

function dominantRole(mesh, face) {
  const geometry = mesh.geometry;
  const skinIndex = geometry?.attributes?.skinIndex;
  const skinWeight = geometry?.attributes?.skinWeight;
  const roles = mesh.userData.roleBones;
  if (!skinIndex || !skinWeight || !roles) return null;
  if (typeof skinIndex.getComponent !== 'function' || typeof skinWeight.getComponent !== 'function') return null;
  const totals = new Map();
  for (const vertex of [face.a, face.b, face.c]) {
    const count = Math.min(4, skinIndex.itemSize, skinWeight.itemSize);
    for (let k = 0; k < count; k++) {
      const weight = Math.max(0, skinWeight.getComponent(vertex, k));
      if (weight <= 0) continue;
      const boneIndex = Math.round(skinIndex.getComponent(vertex, k));
      const role = roles[boneIndex];
      if (!role) continue;
      const key = role.part + ':' + role.side;
      const entry = totals.get(key) || {role, weight: 0};
      entry.weight += weight;
      totals.set(key, entry);
    }
  }
  let best = null;
  for (const entry of totals.values()) if (!best || entry.weight > best.weight) best = entry;
  return best?.role || null;
}

function regionOf(hit, ndcX) {
  const mesh = hit.object;
  const face = hit.face;
  if (!mesh || !face) return {region:'body', side:'center'};
  const fallbackSide = ndcX < 0 ? 'left' : 'right';
  const index = face.materialIndex ?? 0;
  const materials = Array.isArray(mesh.material) ? mesh.material : [mesh.material];
  const kind = mesh.userData.roleMaterials?.[index] ?? materialKind(materials[index]?.name, mesh.name);
  if (kind === 'hair' || kind === 'face') return regionFor(kind, null, fallbackSide);
  return regionFor(kind, dominantRole(mesh, face), fallbackSide);
}

// ---- 抓取锚点：用命中三角形的蒙皮后世界坐标求重心权重，再按权重插值局部锚点 ----

const baryA = new T.Vector3(), baryB = new T.Vector3(), baryC = new T.Vector3();
const vertexA = new T.Vector3(), vertexB = new T.Vector3(), vertexC = new T.Vector3();

function barycentric(point, a, b, c) {
  baryA.subVectors(b, a);
  baryB.subVectors(c, a);
  baryC.subVectors(point, a);
  const d00 = baryA.dot(baryA), d01 = baryA.dot(baryB), d11 = baryB.dot(baryB);
  const d20 = baryC.dot(baryA), d21 = baryC.dot(baryB);
  const denom = d00 * d11 - d01 * d01;
  if (Math.abs(denom) < 1e-12) return [1 / 3, 1 / 3, 1 / 3];
  const v = (d11 * d20 - d01 * d21) / denom;
  const w = (d00 * d21 - d01 * d20) / denom;
  let u = 1 - v - w;
  let weights = [Math.max(0, u), Math.max(0, v), Math.max(0, w)];
  const sum = weights[0] + weights[1] + weights[2];
  if (sum <= 0) return [1 / 3, 1 / 3, 1 / 3];
  return weights.map(weight => weight / sum);
}

/** 为布料网格（上衣/下装/鞋）的命中三角形建立抓取句柄；非布料或缺少材质时返回 null。 */
function grabHandle(mesh, hit) {
  if (!mesh || !hit || hit.object !== mesh || !hit.face) return null;
  const uniforms = mesh.material?.userData?.grab;
  if (!uniforms) return null;
  const indices = [hit.face.a, hit.face.b, hit.face.c];
  // SkinnedMesh.getVertexPosition 已包含骨骼变形（蒙皮后的局部坐标）。
  mesh.getVertexPosition(indices[0], vertexA); mesh.localToWorld(vertexA);
  mesh.getVertexPosition(indices[1], vertexB); mesh.localToWorld(vertexB);
  mesh.getVertexPosition(indices[2], vertexC); mesh.localToWorld(vertexC);
  const weights = barycentric(hit.point, vertexA, vertexB, vertexC);
  // 破口写入绑定姿态坐标：与着色器 varying `shirt`（begin_vertex 的 position）一致。
  const positions = mesh.geometry.attributes.position;
  const bind = indices.map(index => new T.Vector3().fromBufferAttribute(positions, index));
  const bindAnchor = new T.Vector3()
    .addScaledVector(bind[0], weights[0])
    .addScaledVector(bind[1], weights[1])
    .addScaledVector(bind[2], weights[2]);
  const anchor = new T.Vector3();
  const temp = new T.Vector3();
  /** 把蒙皮后的局部方向换算回绑定姿态方向，作为破口轴线。 */
  function bindDirection(posed) {
    if (!mesh.isSkinnedMesh || !mesh.skeleton) return posed.clone();
    const skinIndex = mesh.geometry.attributes.skinIndex;
    const skinWeight = mesh.geometry.attributes.skinWeight;
    if (!skinIndex || !skinWeight) return posed.clone();
    const acc = new T.Matrix4().makeScale(0, 0, 0);
    const boneMatrix = new T.Matrix4();
    for (let v = 0; v < 3; v++) {
      for (let k = 0; k < 4; k++) {
        const weight = skinWeight.getComponent(indices[v], k) * weights[v];
        if (weight <= 0) continue;
        const bone = Math.round(skinIndex.getComponent(indices[v], k));
        const node = mesh.skeleton.bones[bone];
        if (!node) continue;
        boneMatrix.multiplyMatrices(node.matrixWorld, mesh.skeleton.boneInverses[bone]);
        for (let e = 0; e < 16; e++) acc.elements[e] += weight * boneMatrix.elements[e];
      }
    }
    // 与蒙皮公式一致：posed = bindMatrixInverse * Σ(boneMatrix) * bindMatrix * bind。
    acc.premultiply(mesh.bindMatrixInverse).multiply(mesh.bindMatrix);
    return posed.clone().transformDirection(acc.invert());
  }
  return {
    mesh,
    uniforms,
    bindAnchor,
    bindDirection,
    anchorLocal() {
      anchor.set(0, 0, 0);
      for (let k = 0; k < 3; k++) {
        mesh.getVertexPosition(indices[k], temp);
        anchor.addScaledVector(temp, weights[k]);
      }
      return anchor;
    },
  };
}

function actorOf(node, actors) {
  while (node) {
    const actor = actors.find(candidate => candidate.root === node);
    if (actor) return actor;
    node = node.parent;
  }
  return null;
}

/** 命中点的衣物绑定姿态坐标（与破口着色器判断的坐标一致）。 */
function bindPointOfHit(mesh, face, point) {
  const positions = mesh.geometry.attributes.position;
  const indices = [face.a, face.b, face.c];
  mesh.getVertexPosition(indices[0], vertexA); mesh.localToWorld(vertexA);
  mesh.getVertexPosition(indices[1], vertexB); mesh.localToWorld(vertexB);
  mesh.getVertexPosition(indices[2], vertexC); mesh.localToWorld(vertexC);
  const weights = barycentric(point, vertexA, vertexB, vertexC);
  const bind = new T.Vector3();
  const vertex = new T.Vector3();
  for (let k = 0; k < 3; k++) {
    vertex.fromBufferAttribute(positions, indices[k]);
    bind.addScaledVector(vertex, weights[k]);
  }
  return bind;
}

/** 命中点是否落在已破损的透明破口内：是则跳过这一层，继续看后面的表面。 */
function insideTear(hit) {
  const tears = hit.object?.userData?.tears;
  if (!tears?.length || !hit.face) return false;
  const bind = bindPointOfHit(hit.object, hit.face, hit.point);
  return tears.some(tear => tearContains(tear, bind));
}

function pickAt(clientX, clientY) {
  if (!sized) return {actor:null, region:'background', side:'center'};
  pointer.set(clientX/viewWidth*2-1, 1-clientY/viewHeight*2);
  ray.setFromCamera(pointer, camera);
  const actors = activeActors();
  const hits = ray.intersectObjects(actors.map(actor => actor.root), true);
  for (const hit of hits) {
    const actor = actorOf(hit.object, actors);
    if (!actor || insideTear(hit)) continue;
    // 保留原始命中信息，长按袖口时用它换算抓取锚点与三角形权重。
    return {actor, ...regionOf(hit, pointer.x), hit};
  }
  return {actor:null, region:'background', side:'center'};
}

function sameTarget(a, b) {
  return !!a && !!b && a.actor === b.actor && a.region === b.region;
}

// ---- 衣物抓取回弹：位移注入布料材质顶点着色器，任意部位都可拉伸，松手后按阻尼弹簧回落 ----

const grabPlane = new T.Plane();
const grabDelta = new T.Vector3();
const grabTarget = new T.Vector3();
const grabDirection = new T.Vector3();
const grabInverse = new T.Matrix3();
let grab = null;
let cloth = null;
let tearSeq = 0;

function grabbable(hit) {
  // 不限部位：命中任意布料材质（上衣/下装/鞋）即可抓取，非布料由 actor.grab() 返回 null 回退为普通长按。
  return !!hit?.hit && typeof hit.actor?.grab === 'function';
}

function beginGrab(state) {
  const hit = state.hit;
  if (!grabbable(hit)) return false;
  const handle = hit.actor.grab(hit.hit);
  if (!handle) return false;
  dropCloth();
  handle.uniforms.offset.value.set(0, 0, 0);
  // 抓取平面经过初始锚点并正对镜头；拖动求交后换算到蒙皮后的网格局部空间。
  const origin = handle.anchorLocal().clone();
  handle.mesh.localToWorld(origin);
  camera.getWorldDirection(grabDirection);
  grabPlane.setFromNormalAndCoplanarPoint(grabDirection, origin);
  cloth = {
    actor: hit.actor,
    mesh: handle.mesh,
    handle,
    uniforms: handle.uniforms,
    anchorLocal: handle.anchorLocal,
    offset: handle.uniforms.offset.value,
    velocity: new T.Vector3(),
    springing: false,
    strain: 0,
  };
  grab = {
    pointerId: state.id,
    actor: hit.actor,
    region: hit.region,
    side: hit.side,
    startedAt: state.startMs,
    origin,
  };
  state.mode = 'grab';
  clearTimeout(holdTimer);
  holdTimer = 0;
  hit.actor.react('hold', hit.side, Infinity);
  showTouchDot(state.lastX, state.lastY, hit.region, true);
  return true;
}

function updateGrab(e) {
  if (!grab || !cloth) return;
  pointer.set(e.clientX/viewWidth*2-1, 1-e.clientY/viewHeight*2);
  ray.setFromCamera(pointer, camera);
  if (!ray.ray.intersectPlane(grabPlane, grabTarget)) return;
  grabDelta.subVectors(grabTarget, grab.origin);
  // 蒙皮后的位移在网格局部空间注入，世界位移只经过世界矩阵的线性部分。
  grabInverse.setFromMatrix4(cloth.mesh.matrixWorld).invert();
  grabDelta.applyMatrix3(grabInverse);
  const limited = clampStretch(grabDelta);
  cloth.offset.set(limited.x, limited.y, limited.z);
  cloth.velocity.set(0, 0, 0);
  showTouchDot(e.clientX, e.clientY, grab.region, true);
}

function releaseGrab(cancelled) {
  if (!grab) return;
  const ended = grab;
  grab = null;
  ended.actor.settle();
  if (cloth) {
    cloth.springing = true;
    cloth.velocity.set(0, 0, 0);
  }
  if (!cancelled) {
    // 沿用长按事件，region 为实际抓取部位（body/leg/sleeve）；取消不补发互动事件。
    emitInteraction(ended.actor, 'hold', ended.region, ended.side, performance.now() - ended.startedAt, .4);
  }
  hideTouchDotSoon();
}

/** 立即清掉约束与位移（换人、退后台、WebGL 丢失或切屏时使用，不留回弹）。 */
function dropCloth() {
  grab = null;
  if (!cloth) return;
  cloth.uniforms.offset.value.set(0, 0, 0);
  cloth.velocity.set(0, 0, 0);
  cloth.springing = false;
  cloth = null;
}

function updateCloth(dt) {
  if (!cloth) return;
  // 每帧按当前骨骼姿势重建锚点：角色呼吸、转头、挥手时衣物跟着走，不会被误判成额外拉伸。
  cloth.actor.root.updateMatrixWorld(true);
  cloth.uniforms.anchor.value.copy(cloth.anchorLocal());
  if (grab && !cloth.springing) {
    // 只有抓取期间的真实位移才累计破损；自然动作和镜头移动不产生位移。
    cloth.strain = accumulateStrain(cloth.strain, stretchRatio(cloth.offset), dt);
    if (tearReady(cloth.strain)) formTear();
  }
  if (!cloth || !cloth.springing) return;
  if (stepSpring(cloth.offset, cloth.velocity, dt)) {
    cloth.offset.set(0, 0, 0);
    cloth.velocity.set(0, 0, 0);
    cloth = null;
  }
}

/** 把衣物网格当前破口同步到材质 uniform 数组（每件最多 TEAR.MAX 处）。 */
function syncTearUniforms(mesh) {
  const uniforms = mesh?.material?.userData?.tear;
  if (!uniforms) return;
  const tears = mesh.userData.tears || [];
  uniforms.count.value = Math.min(tears.length, TEAR.MAX);
  for (let i = 0; i < TEAR.MAX; i++) {
    const tear = tears[i];
    if (!tear) {
      uniforms.center.value[i].set(0, 0, 0);
      uniforms.direction.value[i].set(1, 0, 0);
      uniforms.size.value[i].set(0, 0);
      uniforms.seed.value[i] = 0;
      continue;
    }
    uniforms.center.value[i].copy(tear.center);
    uniforms.direction.value[i].copy(tear.direction);
    uniforms.size.value[i].set(tear.length, tear.width);
    uniforms.seed.value[i] = tear.seed;
  }
}

/** 达到阈值后写入一处沿拉力方向的破口并释放抓取；单次抓取只触发一次。 */
function formTear() {
  if (!grab || !cloth) return;
  const direction = cloth.handle.bindDirection(cloth.offset);
  if (direction.lengthSq() < 1e-8) return;
  const tears = cloth.mesh.userData.tears || (cloth.mesh.userData.tears = []);
  tears.push({
    seq: ++tearSeq,
    center: cloth.handle.bindAnchor.clone(),
    direction,
    length: TEAR.LENGTH,
    width: TEAR.WIDTH,
    seed: Math.random() * 97,
  });
  if (tears.length > TEAR.MAX) tears.shift();
  syncTearUniforms(cloth.mesh);
  const state = activePointers.get(grab.pointerId);
  if (state) state.mode = 'cancelled';
  releaseGrab(false);
  hint('衣服破了一道口子', 1800);
}

// ---- 每根手指独立的手势状态；同一时刻只允许一个抓取/抚摸点 ----

const activePointers = new Map();
let pinch = null;
let holdTimer = 0, dotTimer = 0, lastBackgroundTap = 0, eventSeq = 0;
// 会话号由原生端在页面就绪时下发；未下发时用随机值，原生端会拒绝这些事件。
let stageSession = 'session-' + Math.random().toString(36).slice(2, 8);

function reactionFor(gesture, region, side) {
  if (gesture === 'hold') return {kind:'hold', side, duration:Infinity};
  if (gesture === 'stroke') {
    if (region === 'hair') return {kind:'stroke-hair', side, duration:1.8};
    if (region === 'face' || region === 'head') return {kind:'stroke-face', side, duration:1.7};
    if (region === 'hand' || region === 'sleeve' || region === 'arm') return {kind:'stroke-arm', side, duration:1.7};
    return {kind:'stroke-body', side, duration:1.7};
  }
  if (region === 'hair') return {kind:'tap-hair', side, duration:1.35};
  if (region === 'face' || region === 'head') return {kind:'tap-face', side, duration:1.25};
  if (region === 'hand') return {kind:'wave', side, duration:1.45};
  if (region === 'sleeve' || region === 'arm') return {kind:'tap-sleeve', side, duration:1.3};
  // 身体、腿等缺少专属动作时保留原来的挥手回退。
  return {kind:'wave', side:'default', duration:1.45};
}

function reactTo(actor, gesture, region, side) {
  const reaction = reactionFor(gesture, region, side);
  actor.react(reaction.kind, reaction.side, reaction.duration);
}

function emitInteraction(actor, gesture, region, side, durationMs, intensity) {
  // 留在页面队列里便于调试，同时通过同源 fetch 交给原生 StageClient 拦截上报。
  const event = {
    type: 'interactionEnded',
    eventId: 'evt-' + (++eventSeq),
    stageSession,
    actorId: actor.id,
    gesture,
    region,
    side,
    durationMs: Math.round(durationMs),
    intensity: Math.round(intensity * 100) / 100,
  };
  const queue = window.__roleInteractionQueue || (window.__roleInteractionQueue = []);
  queue.push(event);
  if (queue.length > 32) queue.shift();
  const payload = [
    event.eventId, event.stageSession, event.actorId, event.gesture,
    event.region, event.side, event.durationMs, event.intensity,
  ].join('|');
  // 原生端校验格式与会话后只记入内存近况；请求失败（离线或页面关闭）不影响本地反馈。
  fetch('./__role/interaction?d=' + encodeURIComponent(payload), {cache:'no-store'})
    .catch(() => {});
}

function showTouchDot(x, y, region, strong = false) {
  if (!touchDot) return;
  touchDot.style.left = x + 'px';
  touchDot.style.top = y + 'px';
  touchDot.dataset.region = region;
  touchDot.classList.toggle('strong', strong);
  touchDot.classList.add('on');
  clearTimeout(dotTimer);
  dotTimer = setTimeout(() => touchDot.classList.remove('on'), strong ? 320 : 260);
}
function hideTouchDot() {
  if (!touchDot) return;
  clearTimeout(dotTimer);
  touchDot.classList.remove('on');
  touchDot.classList.remove('strong');
}
function hideTouchDotSoon() {
  if (!touchDot) return;
  clearTimeout(dotTimer);
  dotTimer = setTimeout(() => hideTouchDot(), 260);
}

function startPinch() {
  const points = [...activePointers.values()];
  if (points.length < 2) return;
  for (const state of points) {
    state.mode = 'pinch';
    state.hit = null;
  }
  const [a, b] = points;
  pinch = {
    ids: [a.id, b.id],
    startDistance: Math.max(1, pinchDistance({x:a.lastX, y:a.lastY}, {x:b.lastX, y:b.lastY})),
    startZoom: zoom,
  };
}
function updatePinch() {
  if (!pinch) return;
  const a = activePointers.get(pinch.ids[0]);
  const b = activePointers.get(pinch.ids[1]);
  if (!a || !b) {
    endPinch();
    return;
  }
  const distance = pinchDistance({x:a.lastX, y:a.lastY}, {x:b.lastX, y:b.lastY});
  zoom = pinchZoom(pinch.startZoom, pinch.startDistance, distance);
  applyCamera();
}
function endPinch() {
  pinch = null;
  for (const state of activePointers.values()) {
    if (state.mode === 'pinch') state.mode = 'cancelled';
  }
}

function cancelSingleGesture() {
  clearTimeout(holdTimer);
  holdTimer = 0;
  releaseGrab(true);
  for (const state of activePointers.values()) {
    if (state.mode === 'stroke' || state.mode === 'hold') state.hit?.actor?.settle(.15);
    state.mode = 'cancelled';
  }
  hideTouchDot();
}

function cancelAllGestures() {
  clearTimeout(holdTimer);
  holdTimer = 0;
  releaseGrab(true);
  for (const state of activePointers.values()) {
    if (state.mode === 'stroke' || state.mode === 'hold') state.hit?.actor?.settle(.12);
  }
  for (const id of activePointers.keys()) {
    try { canvas.releasePointerCapture(id); } catch {}
  }
  activePointers.clear();
  pinch = null;
  hideTouchDot();
}

function beginStroke(state, e) {
  state.mode = 'stroke';
  clearTimeout(holdTimer);
  holdTimer = 0;
  reactTo(state.hit.actor, 'stroke', state.hit.region, state.hit.side);
  showTouchDot(e.clientX, e.clientY, state.hit.region);
}

function beginHold(state) {
  // 命中布料且可抓取时进入局部拉伸；头发、脸、皮肤等保持原来的长按回应。
  if (beginGrab(state)) return;
  state.mode = 'hold';
  clearTimeout(holdTimer);
  holdTimer = 0;
  reactTo(state.hit.actor, 'hold', state.hit.region, state.hit.side);
  showTouchDot(state.lastX, state.lastY, state.hit.region, true);
}

function scheduleHold(pointerId) {
  clearTimeout(holdTimer);
  holdTimer = setTimeout(() => {
    holdTimer = 0;
    if (activePointers.size !== 1) return;
    const state = activePointers.get(pointerId);
    if (!state || state.mode !== 'pending' || !state.hit?.actor) return;
    const decision = decideGesture({
      hasActor: true, path: state.path, elapsedMs: performance.now() - state.startMs, sameTarget: true,
    });
    if (decision === 'hold') beginHold(state);
  }, GESTURE.HOLD_MS + 12);
}

function endPointer(e, cancelled) {
  const state = activePointers.get(e.pointerId);
  if (!state) return;
  activePointers.delete(e.pointerId);
  const now = performance.now();
  if (pinch) {
    if (pinch.ids.includes(state.id)) endPinch();
    hideTouchDot();
    return;
  }
  clearTimeout(holdTimer);
  holdTimer = 0;
  if (cancelled) {
    if (state.mode === 'grab') releaseGrab(true);
    if (state.mode === 'stroke' || state.mode === 'hold') state.hit?.actor?.settle(.12);
    hideTouchDot();
    return;
  }
  if (state.mode === 'pending') {
    if (state.hit?.actor) {
      const up = pickAt(e.clientX, e.clientY);
      const elapsed = now - state.startMs;
      if (acceptsTap({path: state.path, elapsedMs: elapsed, sameTarget: sameTarget(state.hit, up)})) {
        reactTo(state.hit.actor, 'tap', state.hit.region, state.hit.side);
        showTouchDot(e.clientX, e.clientY, state.hit.region);
        emitInteraction(state.hit.actor, 'tap', state.hit.region, state.hit.side, elapsed, .2);
      }
    } else if (state.path <= GESTURE.BACKGROUND_SLOP && now - state.startMs <= GESTURE.TAP_MAX_MS) {
      if (now - lastBackgroundTap < 320) {
        yaw = 0;
        tilt = 0;
        zoom = 1;
        applyCamera();
        lastBackgroundTap = 0;
        hint('视角已复位', 1200);
      } else {
        lastBackgroundTap = now;
      }
    }
  } else if (state.mode === 'stroke') {
    const elapsed = now - state.startMs;
    if (state.hit?.actor) {
      emitInteraction(
        state.hit.actor, 'stroke', state.hit.region, state.hit.side, elapsed,
        strokeIntensity({path: state.path, durationMs: elapsed}),
      );
      state.hit.actor.settle();
    }
  } else if (state.mode === 'hold') {
    const elapsed = now - state.startMs;
    if (state.hit?.actor) {
      emitInteraction(state.hit.actor, 'hold', state.hit.region, state.hit.side, elapsed, .4);
      state.hit.actor.settle();
    }
  } else if (state.mode === 'grab') {
    releaseGrab(false);
  }
  hideTouchDotSoon();
}

canvas.onpointerdown = e => {
  if (!sized) return;
  follow(e);
  const now = performance.now();
  const state = {
    id: e.pointerId, downX: e.clientX, downY: e.clientY,
    lastX: e.clientX, lastY: e.clientY,
    startMs: now, path: 0, hit: null, mode: 'pending',
  };
  try { canvas.setPointerCapture(e.pointerId); } catch {}
  if (pinch) {
    // 第三根手指不参与抓取或缩放，避免误改当前目标。
    state.mode = 'cancelled';
    activePointers.set(e.pointerId, state);
    return;
  }
  if (activePointers.size >= 1) {
    cancelSingleGesture();
    state.mode = 'cancelled';
    activePointers.set(e.pointerId, state);
    if (activePointers.size === 2) startPinch();
    return;
  }
  activePointers.set(e.pointerId, state);
  state.hit = pickAt(e.clientX, e.clientY);
  if (state.hit?.actor) scheduleHold(e.pointerId);
};

canvas.onpointermove = e => {
  const state = activePointers.get(e.pointerId);
  if (!state) {
    follow(e);
    return;
  }
  const now = performance.now();
  const dx = e.clientX - state.lastX;
  const dy = e.clientY - state.lastY;
  const step = Math.hypot(dx, dy);
  state.lastX = e.clientX;
  state.lastY = e.clientY;
  state.path += step;
  if (state.mode === 'pinch') {
    updatePinch();
    return;
  }
  if (state.mode === 'cancelled') return;
  follow(e);
  if (state.mode === 'pending') {
    if (state.hit?.actor) {
      const targetNow = pickAt(e.clientX, e.clientY);
      const decision = decideGesture({
        hasActor: true, path: state.path, elapsedMs: now - state.startMs,
        sameTarget: sameTarget(state.hit, targetNow),
      });
      if (decision === 'stroke') beginStroke(state, e);
      else if (decision === 'hold') beginHold(state);
      else if (decision === 'cancel') state.mode = 'cancelled';
    } else {
      const decision = decideGesture({
        hasActor: false, path: state.path, elapsedMs: now - state.startMs, sameTarget: false,
      });
      if (decision === 'camera') state.mode = 'camera';
    }
  } else if (state.mode === 'camera') {
    yaw = clamp(yaw - dx * .004, -.5, .5);
    tilt = clamp(tilt + dy * .0025, -.12, .18);
    applyCamera();
    showTouchDot(e.clientX, e.clientY, 'camera');
  } else if (state.mode === 'stroke') {
    // 持续抚摸时维持本地动作，抬手后自然回落。
    state.hit.actor.extend(.7);
    showTouchDot(e.clientX, e.clientY, state.hit.region);
  } else if (state.mode === 'grab') {
    updateGrab(e);
  }
};

canvas.onpointerup = e => endPointer(e, false);
canvas.onpointercancel = e => endPointer(e, true);
canvas.addEventListener('lostpointercapture', e => {
  if (activePointers.has(e.pointerId)) endPointer(e, true);
});

// Only self-contained binary VRM files may reach GLTFLoader.
function checkModel(data) {
  const view = new DataView(data);
  const word = offset => view.getUint32(offset, true);
  if (data.byteLength > 32*1024*1024) throw Error('size');
  if (word(0) !== 0x46546c67 || word(4) !== 2 || word(8) !== data.byteLength ||
      word(16) !== 0x4e4f534a || word(12) > data.byteLength-20) throw Error('format');
  const json = JSON.parse(new TextDecoder().decode(new Uint8Array(data, 20, word(12))));
  if (!json.extensions?.VRMC_vrm && !json.extensions?.VRM) throw Error('format');
  if (json.buffers?.length !== 1 || json.buffers[0].uri != null ||
      json.buffers[0].byteLength > data.byteLength ||
      json.accessors?.some(a => a.count < 0 || a.count > data.byteLength) ||
      json.images?.some(i => i.uri != null || !Number.isInteger(i.bufferView))) throw Error('resource');
}

async function readActor(builtin = false, companion = false, url = builtin ? './portrait.vrm' : './bound.vrm') {
  const response = await fetch(url, {cache:'no-store'});
  if (!response.ok) throw Error('read');
  const data = await response.arrayBuffer();
  checkModel(data);
  const manager = new T.LoadingManager();
  manager.setURLModifier(url => {
    if (!url.startsWith('blob:')) throw Error('resource');
    return url;
  });
  const loader = new GLTFLoader(manager);
  if (builtin) loader.register(preparePortrait);
  loader.register(parser => new VRMLoaderPlugin(parser));
  const gltf = await loader.parseAsync(data, '');
  const vrm = gltf.userData.vrm;
  try {
    if (!vrm?.humanoid) throw Error('format');
    // 内置人物的上衣、下装和鞋可按材质单独换装；伙伴与导入模型保留原装。
    let wardrobe = false;
    const clothMeshes = [];
    if (builtin) {
      stylePortrait(vrm.scene,companion);
      if (!companion) {
        wardrobe = applyBuiltinOutfit(vrm.scene, currentOutfit) > 0;
        // 不再限制撕破位置：上衣、下装、鞋的全部布料表面都可抓取。
        vrm.scene.traverse(node => {
          if (node.isMesh && node.material?.userData?.grab) clothMeshes.push(node);
        });
      }
    }
    VRMUtils.rotateVRM0(vrm);
    buildSemantics(vrm);
    const bone = name => vrm.humanoid.getNormalizedBoneNode(name);
    const left = bone('leftUpperArm'), right = bone('rightUpperArm');
    const chest = bone('chest') || bone('spine');
    const head = bone('head');
    const leftElbow = bone('leftLowerArm'), rightElbow = bone('rightLowerArm');
    const leftWrist = bone('leftHand'), rightWrist = bone('rightHand');
    if (!head || !left || !right) throw Error('bones');
    if (builtin) vrm.humanoid.getRawBoneNode('head').scale.multiplyScalar(.88);
    left.rotation.z = -1.36;
    right.rotation.z = 1.36;
    vrm.update(0);
    const leftElbowBase = leftElbow ? leftElbow.rotation.clone() : null;
    const rightElbowBase = rightElbow ? rightElbow.rotation.clone() : null;
    const leftWristBase = leftWrist ? leftWrist.rotation.clone() : null;
    const rightWristBase = rightWrist ? rightWrist.rotation.clone() : null;
    vrm.scene.updateMatrixWorld(true);
    const bounds = new T.Box3().setFromObject(vrm.scene);
    const height = bounds.max.y - bounds.min.y;
    if (!Number.isFinite(height) || height <= 0) throw Error('bounds');
    const root = new T.Group();
    const offset = new T.Group();
    root.add(offset);
    offset.add(vrm.scene);
    offset.position.set(-(bounds.min.x+bounds.max.x)/2, -bounds.min.y + height*.011, 0);
    root.scale.setScalar(1.98/height);
    if (vrm.lookAt) vrm.lookAt.target = target;

    const defaultSide = companion ? 'left' : 'right';
    const expressions = new Set((vrm.expressionManager?.expressions ?? []).map(e => e.expressionName));
    const setExpression = (name, value) => {
      if (!expressions.has(name)) return;
      vrm.expressionManager?.setValue(name, Math.max(0, Math.min(1, value)));
    };
    const clock = () => performance.now() / 1000;
    const smooth = value => value * value * (3 - 2 * value);
    let action = null;

    return {
      id: companion ? 'guest' : 'lead',
      root,
      wardrobe,
      applyOutfit(key) {
        return wardrobe ? applyBuiltinOutfit(root, key) > 0 : false;
      },
      grab(hit) {
        const mesh = hit?.object;
        return mesh?.material?.userData?.grab ? grabHandle(mesh, hit) : null;
      },
      tearCount() {
        return clothMeshes.reduce((sum, mesh) => sum + (mesh.userData.tears?.length || 0), 0);
      },
      undoLastTear() {
        // 跨衣物撤销最近形成的一处破口（按形成顺序序号）。
        let latest = null;
        for (const mesh of clothMeshes) {
          for (const [index, tear] of (mesh.userData.tears || []).entries()) {
            if (!latest || tear.seq > latest.tear.seq) latest = {mesh, index, tear};
          }
        }
        if (!latest) return false;
        latest.mesh.userData.tears.splice(latest.index, 1);
        syncTearUniforms(latest.mesh);
        return true;
      },
      repairTears() {
        let repaired = false;
        for (const mesh of clothMeshes) {
          if (mesh.userData.tears?.length) {
            mesh.userData.tears.length = 0;
            repaired = true;
          }
          syncTearUniforms(mesh);
        }
        return repaired;
      },
      react(kind, side = 'default', duration = 1.4) {
        const start = clock();
        action = {kind, side, start, end: duration === Infinity ? Infinity : start + duration};
      },
      extend(seconds = .7) {
        if (!action) return;
        action.end = Math.max(action.end, clock() + seconds);
      },
      settle(seconds = .25) {
        if (!action) return;
        action.end = Math.min(action.end, clock() + seconds);
      },
      pose(timeNow, phase, x, y, blink, breath, dt) {
        const t = timeNow + phase;
        const now = performance.now() / 1000;
        let kind = '', env = 0, wave = 0;
        if (action) {
          if (now >= action.end) {
            action = null;
          } else {
            kind = action.kind;
            const age = now - action.start;
            const leftTime = action.end - now;
            const fadeIn = Math.min(1, age / .18);
            const fadeOut = action.end === Infinity ? 1 : Math.min(1, leftTime / .28);
            env = Math.min(smooth(fadeIn), smooth(fadeOut));
            wave = kind === 'wave'
              ? Math.sin(Math.PI * Math.min(1, age / (action.end - action.start)))
              : 0;
          }
        }
        const side = action?.side === 'left' || action?.side === 'right' ? action.side : defaultSide;
        const xSign = side === 'left' ? -1 : 1;
        let headX = -y * .16;
        let headY = x * .27 + .035 * Math.sin(t * .7);
        let headZ = .013 * breath;
        let happy = 0, relaxed = 0, surprised = 0;
        let arm = 0;
        if (kind === 'wave') {
          arm = wave;
          headZ += wave * .1;
          happy += wave * .72;
        } else if (kind === 'tap-hair') {
          headX -= .05 * env;
          headY += .04 * xSign * env;
          headZ -= .07 * xSign * env;
          happy += .45 * env;
          relaxed += .2 * env;
        } else if (kind === 'stroke-hair') {
          headX += .03 * env;
          headY += .05 * xSign * env;
          headZ += (.09 * Math.sin(now * 2.2) - .05 * xSign) * env;
          happy += .5 * env;
          relaxed += .3 * env;
        } else if (kind === 'tap-face') {
          headX += .06 * env;
          headZ -= .03 * xSign * env;
          happy += .55 * env;
          relaxed += .2 * env;
        } else if (kind === 'stroke-face') {
          headX += .04 * env;
          headZ -= .05 * xSign * env;
          happy += .4 * env;
          relaxed += .45 * env;
        } else if (kind === 'tap-sleeve') {
          arm = .35 * env;
          headY += .12 * xSign * env;
          headZ -= .04 * xSign * env;
          happy += .3 * env;
          relaxed += .15 * env;
        } else if (kind === 'stroke-arm') {
          arm = .45 * env;
          headY += .1 * xSign * env;
          headZ -= .04 * xSign * env;
          happy += .35 * env;
          relaxed += .25 * env;
        } else if (kind === 'stroke-body') {
          headX += .02 * env;
          headZ += .05 * Math.sin(now * 1.8) * env;
          relaxed += .35 * env;
        } else if (kind === 'hold') {
          headX -= .03 * env;
          headY += .14 * xSign * env;
          headZ -= .08 * xSign * env;
          relaxed += .15 * env;
          surprised += .35 * env;
        }
        head.rotation.set(headX, headY, headZ);
        if (chest) {
          chest.rotation.set(
            breath * .016,
            .035 * Math.sin(.82 * t),
            .015 * breath + (kind === 'stroke-body' ? .02 * Math.sin(now * 2.1) * env : 0),
          );
        }
        const pL = side === 'left' ? arm : 0;
        const pR = side === 'right' ? arm : 0;
        left.rotation.z = -1.36 + .014 * breath + pL * .59;
        right.rotation.z = 1.36 - pR * .59;
        if (leftElbow && leftElbowBase) {
          leftElbow.rotation.set(leftElbowBase.x, leftElbowBase.y - pL * .33, leftElbowBase.z + pL * 2.49);
        }
        if (rightElbow && rightElbowBase) {
          rightElbow.rotation.set(rightElbowBase.x, rightElbowBase.y + pR * .33, rightElbowBase.z - pR * 2.49);
        }
        if (leftWrist && leftWristBase) leftWrist.rotation.z = leftWristBase.z + pL * .33 * Math.sin(t * 15);
        if (rightWrist && rightWristBase) rightWrist.rotation.z = rightWristBase.z + pR * .33 * Math.sin(t * 15);
        setExpression('blink', blink);
        setExpression('happy', happy);
        setExpression('relaxed', relaxed);
        setExpression('surprised', surprised);
        vrm.update(dt);
      },
    };
  } catch (e) {
    VRMUtils.deepDispose(gltf.scene);
    throw e;
  }
}

let revision = 0;
function replace(actor) {
  if (actor === lead) {
    if (lead?.wardrobe) {
      lead.applyOutfit(currentOutfit);
      // 首版破口只保留在本次试穿：重新载入内置人物时清除。
      lead.repairTears?.();
    }
    return resume();
  }
  cancelAllGestures();
  dropCloth();
  lead?.root.removeFromParent();
  if (lead && lead !== portrait) VRMUtils.deepDispose(lead.root);
  lead = actor;
  button.hidden = false;
  scene.add(lead.root);
  if (lead.wardrobe) lead.applyOutfit(currentOutfit);
  // 换模型或重新进入内置人物后不保留上一件衣服的破口。
  lead.repairTears?.();
  resume();
}
window.resetRole = () => {
  cancelAllGestures();
  revision++;
  if (!portrait) return useDefault();
  replace(portrait);
  hint('已使用内置角色');
};
async function useDefault() {
  cancelAllGestures();
  const request = revision;
  hint('正在加载人物…',0);
  try {
    const actor = await readActor(true);
    if (request !== revision) {
      VRMUtils.deepDispose(actor.root);
      return;
    }
    portrait = actor;
    replace(portrait);
    hint('轻点、抚摸或长按人物 · 空白拖动看视角', 2400);
  } catch (error) {
    console.error('Bundled VRM',error);
    if (request !== revision) return;
    hint('人物加载失败，点「内置」重试 · ' + error.message, 0);
  }
}

// 原生端请求的具名模型加载：成功替换主角并回传 shown-<id>，失败保留原模型并回传 failed-<id>。
window.showVRM = async (id, url) => {
  if (!renderer || renderer.getContext().isContextLost()) {
    document.title = 'failed-' + id;
    return hint('需要可用的 WebGL 2');
  }
  cancelAllGestures();
  const request = ++revision;
  hint('正在加载人物…', 0);
  try {
    const actor = await readActor(false, false, url);
    if (request !== revision) {
      VRMUtils.deepDispose(actor.root);
      return;
    }
    replace(actor);
    document.title = 'shown-' + id;
    hint('轻点、抚摸或长按人物 · 空白拖动看视角', 2400);
  } catch (e) {
    if (request !== revision) return;
    console.error('Role model', e);
    hint(e.message === 'size' ? '人物文件不能超过 32 MiB' : '无法载入该 VRM 文件，已保留原形象');
    document.title = 'failed-' + id;
  }
};

// 单品换装：原生端只传规范键；预览、保存和取消都走同一入口，失败时由原生端改回已保存穿搭。
window.showOutfit = key => {
  if (!isCanonicalOutfit(key)) return 'invalid';
  const changed = key !== currentOutfit;
  currentOutfit = key;
  if (!lead) return 'ok';
  if (!lead.wardrobe) return 'unsupported';
  if (!lead.applyOutfit(key)) return 'unsupported';
  // 首版破口只保留在本次试穿：换下/换装后清除旧破口。
  if (changed) lead.repairTears?.();
  return 'ok';
};

// 局部破损的撤销与修复：覆盖当前主角所有内置衣物的会话内破口，不写入好友数据。
window.undoTear = () => {
  if (!lead?.undoLastTear?.()) {
    hint('没有可撤销的破口', 1400);
    return 'none';
  }
  hint('已撤销上一次破口', 1400);
  return 'ok';
};
window.repairCloth = () => {
  if (!lead?.repairTears?.()) {
    hint('衣物没有破口', 1400);
    return 'none';
  }
  hint('已修复全部衣物', 1400);
  return 'ok';
};

let frame = 0, timer = 0, last = 0, start = 0, count = 0, active = true;
function draw(now) {
  const dt = Math.min(.05, (now-last)/1000);
  last = now;
  time += dt;
  if (time-lastTouch > 2) pointer.set(0, 0);
  aim.lerp(pointer, 1-Math.exp(-8*dt));
  target.position.set(aim.x*3, 1.6+aim.y*2, 3);
  function update(actor, phase) {
    const t = time+phase;
    const blink = Math.max(0, 1-Math.abs(t%3.95-3.7)*10);
    actor.pose(time, phase, aim.x, aim.y, blink, Math.sin(2.45*t), dt);
  }
  update(lead, 0);
  if (guest?.root.visible) update(guest, 1.7);
  updateCloth(dt);
  if (renderer.getContext().isContextLost()) throw Error('WebGL 上下文丢失');
  renderer.render(scene, camera);
  count++;
  if (now-start >= 1000) {
    const fps = Math.round(count*1000/(now-start));
    const visible = canvas;
    if (!visible.clientWidth || !visible.clientHeight) {
      throw Error('画布显示尺寸 ' + visible.clientWidth + '×' + visible.clientHeight +
        '，原生视图 ' + nativeWidth + '×' + nativeHeight);
    }
    meter.textContent = '3D · ' + fps + ' FPS';
    count = 0;
    start = now;
  }
}
function stop() {
  cancelAnimationFrame(frame);
  clearTimeout(timer);
}
function animate() {
  stop();
  if (!active || document.hidden) return;
  try {
    if (sized || layout()) draw(performance.now());
    // WebView may throttle animation callbacks. Only one of the two paths runs.
    frame = requestAnimationFrame(animate);
    timer = setTimeout(animate, 250);
  } catch (error) {
    console.error('Role frame failed', error);
    failure.textContent = '绘制失败 · ' + String(error.message || error).slice(0, 100);
    meter.textContent = '绘制中断';
  }
}
function resume() {
  stop();
  if (!lead || !active || document.hidden) return;
  failure.textContent = '';
  meter.textContent = '3D · FPS —';
  start = last = performance.now();
  count = 0;
  sized = false;
  animate();
}
window.stageActive = value => {
  active = value;
  if (!active) {
    cancelAllGestures();
    dropCloth();
  }
  resume();
};
window.stageSize = (width, height) => {
  if (width === nativeWidth && height === nativeHeight) return;
  nativeWidth = width;
  nativeHeight = height;
  resume();
};
/** 原生端在页面就绪时下发会话号，互动事件必须携带它才能被接受。 */
window.setStageSession = id => {
  if (typeof id !== 'string' || !/^[A-Za-z0-9_-]{1,40}$/.test(id)) return false;
  stageSession = id;
  return true;
};
window.addEventListener('resize', () => {
  if (!nativeWidth || Math.round(nativeWidth / devicePixelRatio) !== viewWidth) resume();
});
document.addEventListener('visibilitychange', () => {
  if (document.hidden) {
    cancelAllGestures();
    dropCloth();
  }
  resume();
});
canvas.addEventListener('webglcontextlost', e => {
  e.preventDefault();
  cancelAllGestures();
  dropCloth();
  stop();
  failure.textContent = 'WebGL 已暂停，等待恢复';
});
canvas.addEventListener('webglcontextrestored', () => { hint('WebGL 已恢复'); resume(); });
document.title = 'stage-ready';
useDefault();
