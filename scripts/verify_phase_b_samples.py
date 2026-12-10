"""Generate side-by-side v1 vs v2 (Stage B + scene masks) comparisons on real ARW and 4 scene types."""

import json
import math
import subprocess
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
PROBE = ROOT / ".work/android-m1-ninja/phase_b_probe.exe"
ICC = ROOT / "mobile_android/app/src/main/assets/srgb.icc"
ID_CUBE = ROOT / "shared/test_vectors/identity_17.cube"
NONLIN_CUBE = ROOT / "shared/test_vectors/nonlinear_m1.cube"
OUT_DIR = ROOT / "dist/android-0.6.0-phase-b/comparisons"
REAL_ARW = ROOT / ".work/usb-frame-20261125T145604761565Z/DSC01921.ARW"


def run_probe(args):
    res = subprocess.run([str(PROBE), *map(str, args)], capture_output=True, text=True, check=True)
    return res.stdout.strip()


def make_side_by_side(left_path: Path, right_path: Path, out_path: Path, left_label: str, right_label: str):
    l_img = Image.open(left_path).convert("RGB")
    r_img = Image.open(right_path).convert("RGB")
    if l_img.size != r_img.size:
        r_img = r_img.resize(l_img.size, Image.Resampling.LANCZOS)
    w, h = l_img.size
    if w > 900:
        nh = int(h * 900 / w)
        l_img = l_img.resize((900, nh), Image.Resampling.LANCZOS)
        r_img = r_img.resize((900, nh), Image.Resampling.LANCZOS)
        w, h = l_img.size
    gap = 12
    header = 34
    canvas = Image.new("RGB", (w * 2 + gap, h + header), (245, 242, 236))
    canvas.paste(l_img, (0, header))
    canvas.paste(r_img, (w + gap, header))
    draw = ImageDraw.Draw(canvas)
    try:
        from PIL import ImageFont
        font = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 16)
    except Exception:
        font = None
    draw.text((12, 8), left_label, fill=(30, 30, 34), font=font)
    draw.text((w + gap + 12, 8), right_label, fill=(217, 99, 43), font=font)
    canvas.save(out_path, quality=94)


def gen_backlight_scene(path: Path):
    w, h = 640, 420
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    u, v = x / w, y / h
    r = np.full((h, w), 0.14, dtype=np.float32)
    g = np.full((h, w), 0.16, dtype=np.float32)
    b = np.full((h, w), 0.20, dtype=np.float32)
    # Bright sunlit upper sky + glowing sun disc
    sky_mask = v < 0.55
    r[sky_mask] = 0.82 + 0.16 * (1.0 - v[sky_mask] / 0.55)
    g[sky_mask] = 0.85 + 0.14 * (1.0 - v[sky_mask] / 0.55)
    b[sky_mask] = 0.92 + 0.08 * (1.0 - v[sky_mask] / 0.55)
    sun = np.exp(-((u - 0.5) ** 2 + (v - 0.26) ** 2) / 0.012)
    r += 0.30 * sun
    g += 0.24 * sun
    b += 0.15 * sun
    # Backlit dark foreground building silhouette with subtle brick texture
    bld = (v >= 0.42) & (u > 0.18) & (u < 0.82)
    tex = 0.03 * np.sin(x * 0.4) * np.cos(y * 0.4)
    r[bld] = 0.10 + tex[bld]
    g[bld] = 0.09 + tex[bld]
    b[bld] = 0.11 + tex[bld]
    arr = np.clip(np.stack([r, g, b], axis=-1) * 255.0, 0, 255).astype(np.uint8)
    Image.fromarray(arr).save(path, quality=98)


def gen_portrait_scene(path: Path):
    w, h = 640, 420
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    u, v = x / w, y / h
    arr = np.zeros((h, w, 3), dtype=np.float32)
    arr[..., 0] = 0.30 + 0.10 * (1 - v)
    arr[..., 1] = 0.46 + 0.12 * (1 - v)
    arr[..., 2] = 0.58 - 0.18 * v
    head = ((u - 0.50) / 0.13) ** 2 + ((v - 0.42) / 0.20) ** 2 <= 1.0
    shade = 1.0 - 0.15 * ((u - 0.47) ** 2 + (v - 0.38) ** 2)
    arr[head, 0] = 0.86 * shade[head]
    arr[head, 1] = 0.65 * shade[head]
    arr[head, 2] = 0.53 * shade[head]
    coat = ((u - 0.50) / 0.22) ** 2 + ((v - 0.78) / 0.25) ** 2 <= 1.0
    arr[coat] = [0.16, 0.22, 0.34]
    Image.fromarray(np.clip(arr * 255.0, 0, 255).astype(np.uint8)).save(path, quality=98)


def gen_neon_scene(path: Path):
    w, h = 640, 420
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    u, v = x / w, y / h
    arr = np.full((h, w, 3), [0.05, 0.06, 0.10], dtype=np.float32)
    glow1 = np.exp(-((u - 0.32) ** 2 + (v - 0.45) ** 2) / 0.015)
    glow2 = np.exp(-((u - 0.68) ** 2 + (v - 0.48) ** 2) / 0.015)
    arr[..., 0] += 1.45 * glow1 + 0.15 * glow2
    arr[..., 1] += 0.10 * glow1 + 1.15 * glow2
    arr[..., 2] += 0.75 * glow1 + 1.35 * glow2
    Image.fromarray(np.clip(arr * 255.0, 0, 255).astype(np.uint8)).save(path, quality=98)


def gen_landscape_architecture(path: Path):
    w, h = 640, 420
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    u, v = x / w, y / h
    arr = np.zeros((h, w, 3), dtype=np.float32)
    sky = v < 0.44
    arr[sky] = np.stack([0.38 + 0.15 * v[sky], 0.62 + 0.12 * v[sky], 0.90 - 0.05 * v[sky]], axis=-1)
    grass = ~sky
    arr[grass] = np.stack([
        0.22 + 0.05 * np.sin(x[grass] * 0.25),
        0.56 + 0.08 * np.cos(y[grass] * 0.25),
        np.full_like(x[grass], 0.24),
    ], axis=-1)
    # Fine architectural grid tower in center
    tower = (u > 0.42) & (u < 0.58) & (v > 0.20) & (v < 0.75)
    stripe = ((x.astype(int) + y.astype(int)) % 4 < 2)
    arr[tower & stripe] = [0.85, 0.84, 0.80]
    arr[tower & ~stripe] = [0.22, 0.23, 0.26]
    Image.fromarray(np.clip(arr * 255.0, 0, 255).astype(np.uint8)).save(path, quality=98)


def gen_isoluminant_edge_scene(path: Path):
    w, h = 640, 420
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    u, v = x / w, y / h
    arr = np.empty((h, w, 3), dtype=np.float32)
    # Cool textured cyan-slate background with nearly matched perceptual luminance.
    tex = 0.015 * np.sin(x * 0.18) * np.cos(y * 0.18)
    arr[..., 0] = 0.25 + tex
    arr[..., 1] = 0.66 + tex
    arr[..., 2] = 0.72 + tex
    subj = ((u - 0.50) / 0.22) ** 2 + ((v - 0.50) / 0.28) ** 2 <= 1.0
    arr[subj, 0] = 0.86
    arr[subj, 1] = 0.43
    arr[subj, 2] = 0.43
    Image.fromarray(np.clip(arr * 255.0, 0, 255).astype(np.uint8)).save(path, quality=98)


def gen_rule_of_thirds_scene(path: Path):
    w, h = 640, 420
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    u, v = x / w, y / h
    arr = np.empty((h, w, 3), dtype=np.float32)
    tex = 0.025 * np.sin(x * 0.22 + y * 0.14)
    arr[..., 0] = 0.24 + tex
    arr[..., 1] = 0.34 + tex
    arr[..., 2] = 0.44 + tex
    # Off-center subject centered near left rule-of-thirds intersection (u=0.25, v=0.50).
    head = ((u - 0.25) / 0.085) ** 2 + ((v - 0.36) / 0.13) ** 2 <= 1.0
    arr[head] = [0.88, 0.68, 0.54]
    torso = ((u - 0.25) / 0.125) ** 2 + ((v - 0.64) / 0.22) ** 2 <= 1.0
    arr[torso] = [0.82, 0.30, 0.22]
    Image.fromarray(np.clip(arr * 255.0, 0, 255).astype(np.uint8)).save(path, quality=98)


def gen_split_sky_water_scene(path: Path):
    w, h = 640, 420
    y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    u, v = x / w, y / h
    arr = np.zeros((h, w, 3), dtype=np.float32)
    sky = v < 0.42
    arr[sky] = np.stack([
        0.41 + 0.08 * v[sky],
        0.65 + 0.06 * v[sky],
        0.91 - 0.04 * v[sky],
    ], axis=-1)
    mountain = (v >= 0.42) & (v < 0.65)
    arr[mountain] = [0.16, 0.35, 0.19]
    water = v >= 0.65
    ripple = 0.02 * np.sin(y[water] * 0.45)
    arr[water] = np.stack([
        0.33 + ripple,
        0.57 + ripple,
        0.83 + ripple,
    ], axis=-1)
    trunk = np.abs(u - 0.50) < 0.045
    arr[trunk] = [0.27, 0.19, 0.14]
    Image.fromarray(np.clip(arr * 255.0, 0, 255).astype(np.uint8)).save(path, quality=98)


def make_mask_showcase_grid(rows, out_path: Path):
    gap = 12
    row_header = 34
    cell_w, cell_h = 460, 302
    total_w = cell_w * 2 + gap
    total_h = len(rows) * (cell_h + row_header) + (len(rows) - 1) * gap
    canvas = Image.new("RGB", (total_w, total_h), (245, 242, 236))
    draw = ImageDraw.Draw(canvas)
    try:
        from PIL import ImageFont
        font = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 16)
    except Exception:
        font = None

    for idx, (src_path, mask_path, left_label, right_label) in enumerate(rows):
        y0 = idx * (cell_h + row_header + gap)
        src_img = Image.open(src_path).convert("RGB").resize((cell_w, cell_h), Image.Resampling.LANCZOS)
        mask_img = Image.open(mask_path).convert("RGB").resize((cell_w, cell_h), Image.Resampling.LANCZOS)
        canvas.paste(src_img, (0, y0 + row_header))
        canvas.paste(mask_img, (cell_w + gap, y0 + row_header))
        draw.text((10, y0 + 8), left_label, fill=(30, 30, 34), font=font)
        draw.text((cell_w + gap + 10, y0 + 8), right_label, fill=(217, 99, 43), font=font)

    canvas.save(out_path, quality=95)


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    src_dir = OUT_DIR / "_sources"
    src_dir.mkdir(exist_ok=True)
    report = {"samples": {}}

    # 1. Backlight
    bl_src = src_dir / "backlight.jpg"
    gen_backlight_scene(bl_src)
    bl_v1 = src_dir / "backlight_v1.jpg"
    bl_v2 = src_dir / "backlight_v2.jpg"
    run_probe(["render", bl_src, ID_CUBE, bl_v1, ICC, 0, 0, 0, 1, 0.6, 1.2, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0])
    run_probe(["render", bl_src, ID_CUBE, bl_v2, ICC, 0, 0, 0, 2, 0.0, 1.1, 1.0, 0.15, 0.2, 0.75, 1.0, -0.8, 0.75, 0.0])
    make_side_by_side(bl_v1, bl_v2, OUT_DIR / "v1_vs_v2_backlight.png", "v1 经典 (+0.6EV 过曝风险)", "v2 进阶 (高光-80% 阴影+75% 柔降)")
    v1_arr = np.asarray(Image.open(bl_v1)).astype(np.float32)
    v2_arr = np.asarray(Image.open(bl_v2)).astype(np.float32)
    report["samples"]["backlight"] = {
        "v1_shadow_luma": float(v1_arr[260:380, 180:460].mean()),
        "v2_shadow_luma": float(v2_arr[260:380, 180:460].mean()),
        "v1_sky_luma": float(v1_arr[20:140, 100:540].mean()),
        "v2_sky_luma": float(v2_arr[20:140, 100:540].mean()),
    }

    # 2. Portrait + Skin HSL + Auto Skin Mask
    pt_src = src_dir / "portrait.jpg"
    gen_portrait_scene(pt_src)
    pt_analysis = run_probe(["analyze", pt_src, 1])
    pt_v1 = src_dir / "portrait_v1.jpg"
    pt_v2 = src_dir / "portrait_v2.jpg"
    run_probe(["render", pt_src, NONLIN_CUBE, pt_v1, ICC, 0, 0, 0, 1, 0.0, 1.2, 1.4, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0])
    run_probe(["render", pt_src, NONLIN_CUBE, pt_v2, ICC, 0, 0, 0, 2, 0.0, 1.1, 1.0, 0.45, 0.2, 0.45, 1.0, -0.2, 0.2, -0.15, 0.0, "2,0.35,1.0,0.95,0.0,0.2,0.0,0.0"])
    make_side_by_side(pt_v1, pt_v2, OUT_DIR / "v1_vs_v2_portrait.png", "v1 经典 (直拉饱和偏红黄)", "v2 进阶 (自然饱和+肤色分区提亮)")
    report["samples"]["portrait_detected_regions"] = pt_analysis.splitlines()

    # 3. Neon Night
    nn_src = src_dir / "neon.jpg"
    gen_neon_scene(nn_src)
    nn_v1 = src_dir / "neon_v1.jpg"
    nn_v2 = src_dir / "neon_v2.jpg"
    run_probe(["render", nn_src, ID_CUBE, nn_v1, ICC, 0, 0, 0, 1, 0.5, 1.25, 1.5, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0])
    run_probe(["render", nn_src, ID_CUBE, nn_v2, ICC, 0, 0, 0, 2, 0.5, 1.15, 1.1, 0.25, 0.35, 0.85, 1.0, -0.4, 0.15, 0.0])
    make_side_by_side(nn_v1, nn_v2, OUT_DIR / "v1_vs_v2_neon.png", "v1 经典 (霓虹高光死切)", "v2 进阶 (色域压缩 + 柔和滚降)")

    # 4. Landscape & Fine Architecture + Multi-region Auto Masks (Sky + Foliage)
    ls_src = src_dir / "landscape.jpg"
    gen_landscape_architecture(ls_src)
    ls_analysis = run_probe(["analyze", ls_src, 1])
    ls_v1 = src_dir / "landscape_v1.jpg"
    ls_v2 = src_dir / "landscape_v2.jpg"
    run_probe(["render", ls_src, ID_CUBE, ls_v1, ICC, 0, 0, 0, 1, 0.0, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0])
    # Mask 0 = AutoSky (-0.8EV, cooler -35), Mask 3 = AutoFoliage (+0.3EV, saturation 1.25)
    run_probe([
        "render", ls_src, ID_CUBE, ls_v2, ICC, 0, 0, 0, 2, 0.0, 1.05, 1.0, 0.2, 0.2, 0.4, 1.0, 0.0, 0.0, 0.0, 0.0,
        "0,-0.8,1.1,1.2,-0.3,0.0,-35.0,0.0",
        "3,0.25,1.0,1.25,0.0,0.2,10.0,0.0"
    ])
    make_side_by_side(ls_v1, ls_v2, OUT_DIR / "v1_vs_v2_landscape_masks.png", "v1 经典 (全局)", "v2 进阶 (自动天空压暗变蓝 + 植被提亮)")
    report["samples"]["landscape_detected_regions"] = ls_analysis.splitlines()

    # 5. Real Sony A7C II DSC01921.ARW
    if REAL_ARW.is_file():
        arw_analysis = run_probe(["analyze", REAL_ARW, 1])
        arw_v1 = src_dir / "real_arw_v1.jpg"
        arw_v2 = src_dir / "real_arw_v2.jpg"
        run_probe(["render", REAL_ARW, NONLIN_CUBE, arw_v1, ICC, 1200, 1, 2, 1, 0.0, 1.15, 1.1, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0])
        run_probe(["render", REAL_ARW, NONLIN_CUBE, arw_v2, ICC, 1200, 1, 2, 2, 0.0, 1.15, 1.05, 0.30, 0.25, 0.55, 1.0, -0.5, 0.45, 0.0])
        make_side_by_side(arw_v1, arw_v2, OUT_DIR / "v1_vs_v2_real_arw.png", "DSC01921.ARW v1 经典", "DSC01921.ARW v2 进阶 (HDR余量+高光阴影)")
        report["samples"]["real_arw_detected_regions"] = arw_analysis.splitlines()

    # 6. Mask Algorithm v2 Visual Showcase (isoluminant edge, rule-of-thirds subject, split sky + horizon barrier)
    v2_cases = [
        ("isoluminant", gen_isoluminant_edge_scene, 1, 0.35, "原图：等亮度色度边界", "v2 3通道彩色导向主体蒙版（无色渗）"),
        ("rule_of_thirds", gen_rule_of_thirds_scene, 1, 0.35, "原图：三分法偏置主体 (u=0.25)", "v2 K-means + 2轮GrabCut EM 主体识别"),
        ("split_sky", gen_split_sky_water_scene, 0, 0.35, "原图：树干分割天空 + 下方蓝色水体", "v2 地平线+8方向测地线天空（抑制倒影水体）"),
    ]
    showcase_rows = []
    report["samples"]["mask_v2_showcase"] = {}
    for slug, gen_fn, mask_kind, feather, left_lbl, right_lbl in v2_cases:
        src_p = src_dir / f"v2_{slug}.jpg"
        mask_ppm = src_dir / f"v2_{slug}_mask.ppm"
        gen_fn(src_p)
        analysis = run_probe(["analyze", src_p, 1])
        run_probe(["maskview", src_p, ID_CUBE, mask_ppm, mask_kind, feather])
        showcase_rows.append((src_p, mask_ppm, left_lbl, right_lbl))
        report["samples"]["mask_v2_showcase"][slug] = analysis.splitlines()
    make_mask_showcase_grid(showcase_rows, OUT_DIR / "mask_algo_v2_showcase.png")

    (OUT_DIR / "report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"PHASE_B_SAMPLES_OK: {OUT_DIR}")


if __name__ == "__main__":
    main()
