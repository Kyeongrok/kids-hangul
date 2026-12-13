// 「내 도면」 3D 뷰어. 앱이 Android.model() 로 부품까지 담긴 도면(.mpd)을 넘겨 준다.
// 손가락으로 돌리고(한 손가락) 키우고(두 손가락), 아래 단추로 조립 단계를 하나씩 본다.
import * as THREE from "three";
import { OrbitControls } from "three/addons/controls/OrbitControls.js";
import { LDrawLoader } from "three/addons/loaders/LDrawLoader.js";
import { LDrawConditionalLineMaterial } from "three/addons/materials/LDrawConditionalLineMaterial.js";
import { RoomEnvironment } from "three/addons/environments/RoomEnvironment.js";

const $ = (id) => document.getElementById(id);

const renderer = new THREE.WebGLRenderer({ antialias: true });
renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
renderer.toneMapping = THREE.ACESFilmicToneMapping;
document.body.prepend(renderer.domElement);

const scene = new THREE.Scene();
scene.background = new THREE.Color(0xdde5ee);
scene.environment = new THREE.PMREMGenerator(renderer).fromScene(new RoomEnvironment(), 0.04).texture;

const camera = new THREE.PerspectiveCamera(40, 1, 1, 20000);
const controls = new OrbitControls(camera, renderer.domElement);
controls.enableDamping = true;
controls.enablePan = false;

function resize() {
  const w = window.innerWidth, h = window.innerHeight;
  renderer.setSize(w, h, false);
  camera.aspect = w / Math.max(h, 1);
  camera.updateProjectionMatrix();
}
window.addEventListener("resize", resize);
resize();
renderer.setAnimationLoop(() => {
  controls.update();
  renderer.render(scene, camera);
});

let model = null;
let steps = 1;
let step = 0;

function showStep() {
  $("step").textContent = steps > 1 ? `${step + 1} / ${steps}` : "다 됐어요";
  $("prev").disabled = step <= 0;
  $("next").disabled = step >= steps - 1;
  model?.traverse((c) => {
    if (c.isGroup && c !== model) c.visible = (c.userData.buildingStep ?? 0) <= step;
  });
}
$("prev").addEventListener("click", () => { step = Math.max(0, step - 1); showStep(); });
$("next").addEventListener("click", () => { step = Math.min(steps - 1, step + 1); showStep(); });
$("all").addEventListener("click", () => { step = steps - 1; showStep(); fit(); });

function fit() {
  const box = new THREE.Box3().setFromObject(model);
  if (box.isEmpty()) return;
  const center = box.getCenter(new THREE.Vector3());
  const radius = Math.max(box.getSize(new THREE.Vector3()).length() / 2, 30);
  const fov = THREE.MathUtils.degToRad(camera.fov / 2);
  // 세로 화면이면 좌우가 좁으니 그만큼 멀리.
  const dist = radius / Math.sin(Math.min(fov, Math.atan(Math.tan(fov) * camera.aspect))) * 1.1;
  camera.position.copy(center).addScaledVector(new THREE.Vector3(0.75, 0.6, 1).normalize(), dist);
  controls.target.copy(center);
  camera.near = dist / 100;
  camera.far = dist * 20;
  camera.updateProjectionMatrix();
}

function show(text) {
  const loader = new LDrawLoader();
  loader.setConditionalLineMaterial(LDrawConditionalLineMaterial);
  // 부품은 모두 파일 안에 있다. 밖에서 찾지 않게 없는 주소를 준다.
  loader.setPartsLibraryPath("about:blank/");
  loader.parse(text, (group) => {
    group.rotation.x = Math.PI; // LDraw 는 -Y 가 위
    scene.add(group);
    model = group;
    steps = group.userData.numBuildingSteps || 1;
    // 처음엔 다 만든 모습을 보여 주고, ◀ 로 처음부터 따라 만들 수 있게 한다.
    step = steps - 1;
    $("msg").textContent = "";
    $("bar").hidden = false;
    fit();
    showStep();
  }, (err) => {
    $("msg").textContent = "도면을 그리지 못했어요.\n" + (err?.message || err);
  });
}

const text = window.Android?.model?.() ?? window.__model;
if (text) show(text);
else $("msg").textContent = "도면이 없어요.";
