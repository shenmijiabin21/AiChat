import * as T from 'three';
import {GLTFLoader} from './vendor/loaders/GLTFLoader.js';
import {VRMLoaderPlugin, VRMUtils} from './vendor/three-vrm.module.min.js';
import {makeRoom} from './studio.js';

import {preparePortrait, stylePortrait, contactShadow} from './portrait.js';

const canvas = document.querySelector('canvas');
const notice = document.querySelector('#notice');
const button = document.querySelector('#partner');
const meter = document.querySelector('output');
const failure = document.querySelector('#failure');
const ratio = Math.min(1.5, devicePixelRatio);
const renderer = new T.WebGLRenderer({canvas, antialias:true, alpha:false});
renderer.setPixelRatio(ratio);
const scene = new T.Scene();
const camera = new T.OrthographicCamera(-1, 1, 1, -1, .1, 30);
makeRoom(scene);
let lead, guest, portrait;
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
  const center = closeUp ? 1.55 : 1;
  camera.position.set(0, center + .38, 6);
  camera.lookAt(0, center, 0);
  camera.updateProjectionMatrix();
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
let down;
canvas.onpointerdown = e => {
  follow(e);
  if (e.isPrimary) down = [e.clientX, e.clientY];
};
canvas.onpointermove = follow;
canvas.onpointercancel = () => { down = null; };
canvas.onpointerup = e => {
  if (!e.isPrimary || !down || !lead || !sized) return;
  const distance = Math.hypot(e.clientX-down[0], e.clientY-down[1]);
  down = null;
  if (distance > 14) return;
  follow(e);
  ray.setFromCamera(pointer, camera);
  const actors = guest?.root.visible ? [lead, guest] : [lead];
  const hit = ray.intersectObjects(actors.map(a => a.root), true)[0];
  for (let node = hit?.object; node; node = node.parent) {
    const actor = actors.find(a => a.root === node);
    if (actor) {
      actor.waveAt = time;
      break;
    }
  }
};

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
    if (builtin) stylePortrait(vrm.scene,companion);
    VRMUtils.rotateVRM0(vrm);
    const bone = name => vrm.humanoid.getNormalizedBoneNode(name);
    const left = bone('leftUpperArm'), right = bone('rightUpperArm');
    const chest = bone('chest') || bone('spine');
    const head = bone('head');
    const side = companion ? 'left' : 'right';
    const elbow = bone(side+'LowerArm'), wrist = bone(side+'Hand');
    if (!head || !left || !right) throw Error('bones');
    if (builtin) vrm.humanoid.getRawBoneNode('head').scale.multiplyScalar(.88);
    left.rotation.z = -1.36;
    right.rotation.z = 1.36;
    vrm.update(0);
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
    return {
      root,
      pose(t, x, y, wave, blink, breath, dt) {
        head.rotation.set(-y*.16, x*.27 + .035*Math.sin(t*.7), wave*.1 + .013*breath);
        if (chest) chest.rotation.set(breath*.016, .035*Math.sin(.82*t), .015*breath);
        left.rotation.z = -1.36 + .014*breath + (companion ? wave*.59 : 0);
        right.rotation.z = 1.36 - (companion ? 0 : wave*.59);
        const sign = companion ? -1 : 1;
        if (elbow) elbow.rotation.set(0,sign*(.14+wave*.19),-sign*wave*2.49);
        if (wrist) wrist.rotation.z = wave*.33*Math.sin(t*15);
        vrm.expressionManager?.setValue('blink', blink);
        vrm.expressionManager?.setValue('happy', wave*.72);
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
  if (actor === lead) return resume();
  lead?.root.removeFromParent();
  if (lead && lead !== portrait) VRMUtils.deepDispose(lead.root);
  lead = actor;
  button.hidden = false;
  scene.add(lead.root);
  resume();
}
window.resetRole = () => {
  revision++;
  if (!portrait) return useDefault();
  replace(portrait);
  hint('已使用内置角色');
};
async function useDefault() {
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
    hint('轻点打招呼 · 滑动让视线跟随', 2000);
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
    hint('轻点打招呼 · 滑动让视线跟随', 2000);
  } catch (e) {
    if (request !== revision) return;
    console.error('Role model', e);
    hint(e.message === 'size' ? '人物文件不能超过 32 MiB' : '无法载入该 VRM 文件，已保留原形象');
    document.title = 'failed-' + id;
  }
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
    const wave = Math.max(0, Math.min(1, (time-(actor.waveAt ?? -10))/1.45));
    const blink = Math.max(0, 1-Math.abs(t%3.95-3.7)*10);
    actor.pose(t, aim.x, aim.y, Math.sin(Math.PI*wave), blink, Math.sin(2.45*t), dt);
  }
  update(lead, 0);
  if (guest?.root.visible) update(guest, 1.7);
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
window.stageActive = value => { active = value; resume(); };
window.stageSize = (width, height) => {
  if (width === nativeWidth && height === nativeHeight) return;
  nativeWidth = width;
  nativeHeight = height;
  resume();
};
window.addEventListener('resize', () => {
  if (!nativeWidth || Math.round(nativeWidth / devicePixelRatio) !== viewWidth) resume();
});
document.addEventListener('visibilitychange', resume);
canvas.addEventListener('webglcontextlost', e => {
  e.preventDefault();
  stop();
  failure.textContent = 'WebGL 已暂停，等待恢复';
});
canvas.addEventListener('webglcontextrestored', () => { hint('WebGL 已恢复'); resume(); });
document.title = 'stage-ready';
useDefault();
