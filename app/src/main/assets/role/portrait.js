import * as T from 'three';
import {findItem, parseOutfit} from './wardrobe.js';
import {CLOTH, TEAR} from './cloth.js';

// Only the bundled avatar has these named texture sets. Preserve the authored
// eye highlights, lash line and mouth layers, including their original shading.
export function preparePortrait(parser) {
  for (const m of parser.json.materials) {
    if (!/_(SKIN|CLOTH|HAIR)$/.test(m.name)) continue;
    delete m.extensions.KHR_materials_unlit;
    delete m.extensions.VRMC_materials_mtoon;
    delete m.emissiveTexture;
    m.emissiveFactor = [0, 0, 0];
    m.pbrMetallicRoughness.metallicFactor = 0;
    m.pbrMetallicRoughness.roughnessFactor =
      m.name.endsWith('_HAIR') ? .42 : m.name.endsWith('_SKIN') ? .59 : .83;
  }
  return {name:'AiChatPortrait'};
}

// Tileable height field for cloth. The mip chain fades the weave at a distance.
function weave() {
  const data = new Uint8Array(256*256);
  for (let y=0; y<256; y++) for (let x=0; x<256; x++) {
    const u=x*Math.PI/4, v=y*Math.PI/4;
    data[y*256+x] = 128 + 48*Math.cos(u) + 38*Math.cos(v) + 26*Math.sin((u+v)/2);
  }
  const map = new T.DataTexture(data,256,256,T.RedFormat);
  map.wrapS = map.wrapT = T.RepeatWrapping;
  map.repeat.set(5,5);
  map.generateMipmaps = true;
  map.magFilter = T.LinearFilter;
  map.minFilter = T.LinearMipmapLinearFilter;
  map.needsUpdate = true;
  return map;
}

export function stylePortrait(root, companion) {
  const fabric = weave();
  root.traverse(node => {
    const m = node.material;
    if (!m?.isMeshStandardMaterial) return;
    const skin = m.name.endsWith('_SKIN');
    const hair = m.name.endsWith('_HAIR');
    if (m.name.endsWith('_CLOTH')) {
      if (!m.name.startsWith('Shoes')) {
        m.bumpMap = fabric;
        m.bumpScale = .028;
      }
      const tops = m.name.startsWith('Tops');
      if (tops) m.color.set(companion ? 0x80bcc3 : 0xe8cfcb);
      // 上衣、下装、鞋的全部布料表面都可抓取拉伸：位移在蒙皮之后按锚点半径衰减，
      // 零位移时与未抓取完全一致；不再限制部位（躯干、腿部、袖口均可）。
      const grab = {
        anchor: {value: new T.Vector3()},
        offset: {value: new T.Vector3()},
        radius: {value: CLOTH.RADIUS},
      };
      // 局部破损：每件衣物最多 TEAR.MAX 处破口，数据在绑定姿态坐标里，随骨骼运动贴合衣料。
      const tear = {
        count: {value: 0},
        center: {value: Array.from({length: TEAR.MAX}, () => new T.Vector3())},
        direction: {value: Array.from({length: TEAR.MAX}, () => new T.Vector3(1, 0, 0))},
        size: {value: Array.from({length: TEAR.MAX}, () => new T.Vector2())},
        seed: {value: Array.from({length: TEAR.MAX}, () => 0)},
      };
      m.userData.grab = grab;
      m.userData.tear = tear;
      // 上衣独有：下摆滚边与褶皱着色，由衣柜 uniform 改颜色和强度。
      const trim = tops ? {value: new T.Color(companion ? 0x51767b : 0x938280)} : null;
      const strength = tops ? {value: .37} : null;
      if (tops) m.userData.knit = {trim, strength};
      m.customProgramCacheKey = () => tops ? 'knit-v5' : 'cloth-grab-v1';
      m.onBeforeCompile = shader => {
        shader.uniforms.uGrabAnchor = grab.anchor;
        shader.uniforms.uGrabOffset = grab.offset;
        shader.uniforms.uGrabRadius = grab.radius;
        shader.uniforms.uTearCount = tear.count;
        shader.uniforms.uTearCenter = tear.center;
        shader.uniforms.uTearDir = tear.direction;
        shader.uniforms.uTearSize = tear.size;
        shader.uniforms.uTearSeed = tear.seed;
        if (tops) {
          shader.uniforms.uTrim = trim;
          shader.uniforms.uTrimStrength = strength;
        }
        shader.vertexShader =
          'uniform vec3 uGrabAnchor;\nuniform vec3 uGrabOffset;\nuniform float uGrabRadius;\nvarying vec3 shirt;\n' +
          shader.vertexShader.replace(
            '#include <begin_vertex>', '#include <begin_vertex>\nshirt = position;'
          ).replace(
            '#include <skinning_vertex>', `#include <skinning_vertex>
            float grabDistance = distance(transformed, uGrabAnchor);
            float grabWeight = smoothstep(uGrabRadius, 0.0, grabDistance);
            transformed += uGrabOffset * (grabWeight * grabWeight);
          `);
        // 上衣：下摆滚边与褶皱使用绑定姿态坐标（shirt）；其余布料只用破口逻辑。
        const trimCode = tops ? `
            float hem = min(shirt.y-.83, .32-abs(shirt.x));
            float stripe = 1.-smoothstep(.002,.004,abs(hem-.019));
            stripe += 1.-smoothstep(.001,.003,abs(hem-.029));
            diffuseColor.rgb = mix(diffuseColor.rgb, uTrim, clamp(stripe,0.,1.)*uTrimStrength);
            float folds = sin(shirt.x*103.+5.*shirt.y+2.*sin(19.*shirt.y));
            diffuseColor.rgb *= 1.+.052*folds*(1.-smoothstep(.83,1.14,shirt.y));
            diffuseColor.rgb *= .86+.14*smoothstep(0.,.10,hem);
        ` : '';
        shader.fragmentShader =
          (tops ? 'uniform vec3 uTrim;\nuniform float uTrimStrength;\n' : '') + `uniform int uTearCount;
uniform vec3 uTearCenter[${TEAR.MAX}];
uniform vec3 uTearDir[${TEAR.MAX}];
uniform vec2 uTearSize[${TEAR.MAX}];
uniform float uTearSeed[${TEAR.MAX}];
varying vec3 shirt;
float tearNoise(vec3 p, float seed) {
  vec3 q = p * 1.7 + seed;
  return fract(sin(dot(q, vec3(12.9898, 78.233, 37.719))) * 43758.5453);
}
` + shader.fragmentShader.replace(
            '#include <color_fragment>', `#include <color_fragment>${trimCode}
            for (int i = 0; i < ${TEAR.MAX}; i++) {
              if (i >= uTearCount) break;
              vec3 rel = shirt - uTearCenter[i];
              float along = dot(rel, uTearDir[i]);
              float across = length(rel - uTearDir[i] * along);
              float halfLen = max(uTearSize[i].x * .5, .0001);
              float lens = 1. - clamp(along / halfLen, -1., 1.) * clamp(along / halfLen, -1., 1.);
              float fiber = tearNoise(shirt * 160., uTearSeed[i]);
              float rim = uTearSize[i].y * lens;
              if (lens > 0. && across < rim * (.82 + .36 * fiber)) discard;
              float edge = rim * (1.3 + .9 * fiber);
              if (lens > 0. && across < edge) {
                diffuseColor.rgb = mix(diffuseColor.rgb * .52, diffuseColor.rgb,
                  smoothstep(rim * (.9 + .2 * fiber), edge, across));
              }
            }
          `);
      };
    }
    if (hair && companion) m.color.set(0x514774);
    if (skin) {
      // Bake gentle occlusion under the fringe and along garment boundaries.
      const pos = node.geometry.attributes.position;
      const rgb = new Float32Array(pos.count*3);
      const face = m.name.startsWith('Face');
      for (let i=0; i<pos.count; i++) {
        const x = Math.abs(pos.getX(i)), y = pos.getY(i);
        const shade = face ? .16*T.MathUtils.smoothstep(y,1.46,1.54)
          : .18*Math.exp(-(((y-.70)/.045)**2)) + .14*Math.exp(-(((y-1.35)/.045)**2));
        const blush = face ? .12*Math.exp(-(((x-.044)/.023)**2 + ((y-1.42)/.014)**2)) : 0;
        rgb.set([1-shade,1-shade-blush,1-shade-.65*blush],3*i);
      }
      node.geometry.setAttribute('color',new T.BufferAttribute(rgb,3));
      m.vertexColors = true;
    }
    if (!hair && !skin) return;
    if (m.normalMap) m.normalScale.multiplyScalar(hair ? .72 : .35);
    // Keep Three's GGX direct lighting. Add a warm grazing tint to skin and
    // a narrow, direction-dependent reflection to the hair.
    m.customProgramCacheKey = () => hair ? 'hair-v1' : 'skin-v1';
    m.onBeforeCompile = shader => {
      const accent = hair ? `
        float band = pow(max(0., 1. - abs(normal.y - .24)), 12.);
        outgoingLight += vec3(.12,.085,.068)*band*(.35+.65*max(normal.z,0.));
      ` : `
        float edge = pow(1.-clamp(dot(normal,normalize(vViewPosition)),0.,1.), 3.);
        outgoingLight += diffuseColor.rgb * vec3(.14,.048,.038) * edge;
      `;
      shader.fragmentShader = shader.fragmentShader.replace('#include <opaque_fragment>',
        accent + '\n#include <opaque_fragment>');
    };
  });
}

/**
 * 按衣柜键给内置人物的上衣、下装和鞋设置材质变体，返回被改动的材质数。
 * 只作用于当前实例自己的材质（glTF 每次加载都会新建材质），
 * 另一位角色或导入模型不受影响。原始颜色在首次改动前保存，用于还原默认单品。
 */
export function applyBuiltinOutfit(root, key) {
  const outfit = parseOutfit(key);
  let matched = 0;
  root.traverse(node => {
    const m = node.material;
    if (!m?.isMeshStandardMaterial) return;
    const name = m.name || '';
    let item = null;
    if (name.startsWith('Tops_')) item = findItem('top', outfit.top);
    else if (name.startsWith('Bottoms_')) item = findItem('bottom', outfit.bottom);
    else if (name.startsWith('Shoes_')) item = findItem('shoes', outfit.shoes);
    if (!item) return;
    const authored = m.userData.authoredColor || (m.userData.authoredColor = m.color.clone());
    if (item.tint == null) m.color.copy(authored);
    else m.color.setHex(item.tint);
    if (item.trim != null && m.userData.knit) {
      m.userData.knit.trim.value.setHex(item.trim);
      m.userData.knit.strength.value = item.stripe ?? .37;
    }
    matched++;
  });
  return matched;
}

export function contactShadow() {
  const canvas = document.createElement('canvas');
  canvas.width = canvas.height = 128;
  const ctx = canvas.getContext('2d');
  const fade = ctx.createRadialGradient(64,64,0,64,64,64);
  fade.addColorStop(0,'rgba(34,19,50,.48)');
  fade.addColorStop(.42,'rgba(41,23,56,.22)');
  fade.addColorStop(1,'rgba(41,23,56,0)');
  ctx.fillStyle = fade;
  ctx.fillRect(0,0,128,128);
  const mesh = new T.Mesh(new T.PlaneGeometry(.93,.53),new T.MeshBasicMaterial({
    map:new T.CanvasTexture(canvas), transparent:true, depthWrite:false,
  }));
  mesh.rotation.x = -Math.PI/2;
  mesh.position.y = .023;
  return mesh;
}
