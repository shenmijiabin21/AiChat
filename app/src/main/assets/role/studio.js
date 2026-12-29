import * as T from 'three';

const orb = new T.SphereGeometry(1, 24, 16);
const cube = new T.BoxGeometry();
const materials = new Map();
function place(parent, object, x, y, z) {
  object.position.set(x, y, z);
  parent.add(object);
  return object;
}
function shape(geometry, parent, color, x, y, z, w, h, d) {
  if (!materials.has(color)) materials.set(color, new T.MeshStandardMaterial({color}));
  const mesh = place(parent, new T.Mesh(geometry, materials.get(color)), x, y, z);
  mesh.scale.set(w, h, d);
  return mesh;
}
const ball = shape.bind(null, orb);
const box = shape.bind(null, cube);

export function makeRoom(scene) {
  scene.background = new T.Color(0xe6daef);
  scene.add(new T.HemisphereLight(0xfff5f1, 0xd9ceef, 1.62));
  place(scene, new T.DirectionalLight(0xffeddf, 2.05), -3, 4, 5);
  place(scene, new T.DirectionalLight(0xd1e4ff, 1.38), 3, 3, -4);
  box(scene, 0xdec1ae, 0, -.06, 0, 20, .1, 10);
  box(scene, 0xe4d9ec, 0, 2, -1.45, 20, 4, .1);
  box(scene, 0xffefe0, 0, .085, -1.36, 20, .17, .05);
  ball(scene, 0xad9cca, 0, 0, 0, 1.77, .012, .87);
  ball(scene, 0xd7c7e4, 0, .007, 0, 1.65, .012, .79);
  // A recessed sky-blue window with clouds, a sill and curtains
  box(scene, 0xfff8ed, -.74, 1.74, -1.34, 1.8, 1.72, .08);
  box(scene, 0x92ceee, -.74, 1.74, -1.29, 1.66, 1.58, .03);
  ball(scene, 0xffedac, -1.2, 2.1, -1.25, .18, .18, .018);
  for (let i=0; i<5; i++) {
    ball(scene, 0xfffaff, -1.39+i*.14, 1.6, -1.225, .16, .08+.03*(i%3), .03);
    ball(scene, 0xf0a5b3, -1.77+i*.088, 1.68, -1.09, .085, 1.08, .091);
  }
  box(scene, 0xfff8ed, -.74, 1.74, -1.17, .055, 1.65, .05);
  box(scene, 0xfff8ed, -.74, 1.74, -1.17, 1.7, .055, .05);
  box(scene, 0xfff8ed, -.74, .86, -1.18, 1.92, .09, .35);
  for (let i=0; i<2; i++) {
    const y = .48+i*.68;
    box(scene, 0xb08071, 1.4, y, -1.12, 1.3, .065, .46);
    [0x73639c,0xda8490,0xf6ca80,0x62abaa].forEach((color,j) => {
      const h = .28 + .047*((i+j)%3);
      box(scene, color, .96+j*.108, y+.033+h/2, -1.09, .1, h, .21);
      box(scene, 0xffedcd, .96+j*.108, y+.12, -.979, .09, .027, .016);
    });
  }
  ball(scene, 0xe68c75, 1.72, 1.31, -1.09, .16, .16, .16);
  for (let i=-2; i<=2; i++) {
    ball(scene, 0x55998a, 1.72+i*.078, 1.56, -1.09, .067, .216, .066).rotation.z = -i*.49;
  }
}
