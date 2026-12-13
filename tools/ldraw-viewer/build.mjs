// 「내 도면」 뷰어 번들. 결과물은 저장소에 같이 넣어 두므로 gradle 빌드만으로 앱이 돈다.
// 다시 만들 때: cd tools/ldraw-viewer && npm install && npm run build
import * as esbuild from "esbuild";
import { cpSync, mkdirSync } from "node:fs";

const out = "../../app/src/main/assets/ldraw-viewer";
mkdirSync(out, { recursive: true });
await esbuild.build({
  entryPoints: ["src/viewer.js"],
  bundle: true,
  minify: true,
  format: "iife",
  target: "chrome100",
  outfile: `${out}/viewer.js`,
  legalComments: "none",
});
cpSync("src/viewer.html", `${out}/index.html`);
console.log("built ->", out);
