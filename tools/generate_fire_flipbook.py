#!/usr/bin/env python3
"""Offline 2D buoyant Navier-Stokes + MacCormack + Vorticity Confinement fluid fire simulator.

Generates two seamless 32-frame (8x4, 128x192 per cell -> 1024x768) RGBA PNG flipbook atlases:
  - app/src/main/assets/textures/fire_body_atlas.png  (TRANSPARENT pass, dilated fiery RGB on alpha=0)
  - app/src/main/assets/textures/fire_core_atlas.png  (ADD pass, incandescent plasma core + bloom)

Run on a host with numpy (e.g. DevBox):
    python3 tools/generate_fire_flipbook.py --out app/src/main/assets/textures
"""

import argparse
import math
import struct
import zlib
from pathlib import Path

import numpy as np

W, H = 128, 192
COLS, ROWS = 8, 4
LOOP = COLS * ROWS  # 32 frames
WARMUP = 85
TOTAL = WARMUP + 2 * LOOP
DT = 0.11
SUBSTEPS = 3


def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def write_png_rgba(path: Path, rgba: np.ndarray):
    """Write a lossless 8-bit RGBA PNG using only stdlib zlib/struct."""
    h, w, c = rgba.shape
    assert c == 4 and rgba.dtype == np.uint8
    raw = bytearray()
    for y in range(h):
        raw.append(0)  # Filter type 0 (None)
        raw.extend(rgba[y].tobytes())
    compressed = zlib.compress(bytes(raw), level=9)

    def chunk(tag: bytes, data: bytes) -> bytes:
        crc = zlib.crc32(tag + data) & 0xFFFFFFFF
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)

    ihdr = struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", compressed) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)


def bilinear_sample(field: np.ndarray, sx: np.ndarray, sy: np.ndarray) -> np.ndarray:
    x0 = np.floor(sx).astype(np.int32)
    y0 = np.floor(sy).astype(np.int32)
    fx = sx - x0
    fy = sy - y0
    x0c = np.clip(x0, 0, W - 1)
    x1c = np.clip(x0 + 1, 0, W - 1)
    y0c = np.clip(y0, 0, H - 1)
    y1c = np.clip(y0 + 1, 0, H - 1)
    v00 = field[y0c, x0c]
    v10 = field[y0c, x1c]
    v01 = field[y1c, x0c]
    v11 = field[y1c, x1c]
    return (v00 * (1.0 - fx) + v10 * fx) * (1.0 - fy) + (v01 * (1.0 - fx) + v11 * fx) * fy


def maccormack_advect(field: np.ndarray, vx: np.ndarray, vy: np.ndarray, dt: float,
                      gx: np.ndarray, gy: np.ndarray) -> np.ndarray:
    """2nd-order MacCormack advection with min/max limiter to preserve crisp curling tongues."""
    bx = gx - vx * dt
    by = gy - vy * dt
    phi_hat = bilinear_sample(field, bx, by)
    fx = gx + vx * dt
    fy = gy + vy * dt
    phi_rev = bilinear_sample(phi_hat, fx, fy)
    phi = phi_hat + 0.5 * (field - phi_rev)

    # Local min/max clamp around backtraced cell prevents ringing/overshoot.
    x0 = np.clip(np.floor(bx).astype(np.int32), 0, W - 1)
    x1 = np.clip(x0 + 1, 0, W - 1)
    y0 = np.clip(np.floor(by).astype(np.int32), 0, H - 1)
    y1 = np.clip(y0 + 1, 0, H - 1)
    n00 = field[y0, x0]
    n10 = field[y0, x1]
    n01 = field[y1, x0]
    n11 = field[y1, x1]
    lo = np.minimum(np.minimum(n00, n10), np.minimum(n01, n11))
    hi = np.maximum(np.maximum(n00, n10), np.maximum(n01, n11))
    return np.clip(phi, lo, hi)


def fft_gaussian(field: np.ndarray, k2: np.ndarray, sigma_k: float) -> np.ndarray:
    filt = np.exp(-sigma_k * k2)
    return np.fft.irfft2(np.fft.rfft2(field) * filt, s=field.shape)


def simulate() -> list[np.ndarray]:
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float64)
    nx = (xx / (W - 1.0)) * 2.0 - 1.0  # -1..+1 left->right
    ny = 1.0 - (yy / (H - 1.0))        # 0 at bottom, 1 at top

    # Frequency grid for FFT Poisson projection & Gaussian smoothing.
    ky = np.fft.fftfreq(H)[:, None] * 2.0 * math.pi
    kx = np.fft.rfftfreq(W)[None, :] * 2.0 * math.pi
    k2 = kx * kx + ky * ky
    inv_k2 = np.where(k2 > 1e-12, -1.0 / np.maximum(k2, 1e-12), 0.0)
    ikx = 1j * kx
    iky = 1j * ky

    # Rounded hearth bottom envelope & clean edge containment.
    bot_curve = 0.055 + 0.085 * nx * nx
    bottom_mask = smoothstep(bot_curve - 0.025, bot_curve + 0.055, ny)
    side_damp = 1.0 - smoothstep(0.70, 0.96, np.abs(nx))
    top_damp = 1.0 - smoothstep(0.84, 0.985, ny)
    domain_mask = bottom_mask * side_damp * top_damp

    vx = np.zeros((H, W), dtype=np.float64)
    vy = np.zeros((H, W), dtype=np.float64)
    T = np.zeros((H, W), dtype=np.float64)

    sub_dt = DT / SUBSTEPS
    frames = []

    for step in range(TOTAL):
        t_now = step * DT
        for sub in range(SUBSTEPS):
            ts = t_now + sub * sub_dt

            # 4 pulsing base emitter plumes forming a lush, lively, broad hearth (not a narrow candle wick).
            e0 = np.exp(-((nx - 0.00 - 0.06 * math.sin(ts * 2.1)) / 0.29) ** 2
                        - ((ny - 0.16) / 0.082) ** 2) * (1.06 + 0.22 * math.sin(ts * 2.9))
            e1 = np.exp(-((nx + 0.25 + 0.07 * math.cos(ts * 2.5)) / 0.20) ** 2
                        - ((ny - 0.19) / 0.078) ** 2) * (0.94 + 0.30 * math.sin(ts * 3.7 + 1.1))
            e2 = np.exp(-((nx - 0.25 + 0.07 * math.sin(ts * 2.8 + 0.7)) / 0.20) ** 2
                        - ((ny - 0.195) / 0.078) ** 2) * (0.94 + 0.30 * math.cos(ts * 3.3 + 0.5))
            e3 = np.exp(-((nx - 0.05 * math.cos(ts * 4.1)) / 0.17) ** 2
                        - ((ny - 0.24) / 0.075) ** 2) * (0.82 + 0.32 * math.sin(ts * 4.6 + 2.0))
            emitter = np.clip((e0 + 0.78 * e1 + 0.78 * e2 + 0.56 * e3) * bottom_mask, 0.0, 1.38)

            # Inject heat cleanly at base.
            T = np.maximum(T, emitter * 1.10)
            T = np.clip(T + emitter * 2.5 * sub_dt, 0.0, 1.45)

            # Buoyant upward lift (negative vy = upward in row coordinates).
            # Extra upper lift breaks mushroom caps into sharp upward-licking wispy tongues.
            t_pos = np.maximum(T, 0.0)
            vy -= (emitter * 14.5 + (t_pos ** 1.15) * 19.2 + 4.8 * ny * t_pos) * sub_dt

            # Multi-frequency convective sway + balanced inward thermal draft pinch.
            sway = (
                2.8 * math.sin(ts * 2.05 + 0.3) * np.sin(ny * 5.6 - ts * 2.9)
                + 2.3 * math.cos(ts * 3.10 + 1.4) * np.cos(ny * 8.4 - ts * 3.8)
                + 1.8 * math.sin(ts * 4.30 + 2.2) * np.sin(nx * 5.2 + ny * 9.8 - ts * 4.6)
            )
            vx += sway * np.clip(ny - 0.06, 0.0, 1.0) * (0.50 + 0.90 * t_pos) * sub_dt
            vx -= nx * np.clip(ny - 0.22, 0.0, 1.0) * 4.4 * sub_dt

            # Stronger vorticity confinement on FFT-smoothed curl for dramatic Kelvin-Helmholtz flame curls.
            dvx_dy = (np.roll(vx, -1, axis=0) - np.roll(vx, 1, axis=0)) * 0.5
            dvy_dx = (np.roll(vy, -1, axis=1) - np.roll(vy, 1, axis=1)) * 0.5
            curl = dvy_dx - dvx_dy
            curl_s = fft_gaussian(curl, k2, 2.0)
            mag = np.abs(curl_s)
            dmx = (np.roll(mag, -1, axis=1) - np.roll(mag, 1, axis=1)) * 0.5
            dmy = (np.roll(mag, -1, axis=0) - np.roll(mag, 1, axis=0)) * 0.5
            norm = np.sqrt(dmx * dmx + dmy * dmy) + 1e-6
            eps = 5.6
            vx += eps * (dmy / norm) * curl_s * sub_dt * (0.40 + 0.60 * smoothstep(0.10, 0.42, ny))
            vy -= eps * (dmx / norm) * curl_s * sub_dt * (0.40 + 0.60 * smoothstep(0.10, 0.42, ny))

            # Mild viscous velocity smoothing for clean coherent eddies.
            vx = fft_gaussian(vx, k2, 0.75)
            vy = fft_gaussian(vy, k2, 0.75)

            # Exact FFT Poisson pressure projection (divergence-free incompressible flow).
            vx_hat = np.fft.rfft2(vx)
            vy_hat = np.fft.rfft2(vy)
            div_hat = ikx * vx_hat + iky * vy_hat
            p_hat = div_hat * inv_k2
            vx = np.fft.irfft2(vx_hat - ikx * p_hat, s=(H, W))
            vy = np.fft.irfft2(vy_hat - iky * p_hat, s=(H, W))

            # Damp boundary velocities smoothly.
            vx *= domain_mask
            vy *= domain_mask

            # 2nd-order MacCormack advection of velocity & temperature.
            vx = maccormack_advect(vx, vx, vy, sub_dt, xx, yy) * 0.992
            vy = maccormack_advect(vy, vx, vy, sub_dt, xx, yy) * 0.992
            T = maccormack_advect(T, vx, vy, sub_dt, xx, yy)

            # Rising high-frequency detail erosion on upper tongues so flames split into flickering wisps.
            erode_wave = (
                0.5
                + 0.30 * np.sin(nx * 14.0 + ny * 18.0 - ts * 7.8)
                + 0.20 * np.cos(nx * 22.0 - ny * 26.0 + ts * 10.4)
            )
            cool_rate = (0.36 + 0.92 * (ny ** 1.35) + 0.55 * (ny ** 1.8) * erode_wave)
            T = np.clip(T * np.exp(-cool_rate * sub_dt) - 0.045 * (ny ** 1.4) * sub_dt, 0.0, 1.45)
            T *= domain_mask

        if step >= WARMUP:
            frames.append(T.astype(np.float32).copy())

    assert len(frames) == 2 * LOOP
    return frames


def encode_atlases(frames: list[np.ndarray]) -> tuple[np.ndarray, np.ndarray, list[np.ndarray]]:
    """Loop-blend scalar temperature T, then encode TRANSPARENT body and ADD core atlases."""
    # Frequency grid for soft Gaussian halo blur on core pass.
    ky = np.fft.fftfreq(H)[:, None] * 2.0 * math.pi
    kx = np.fft.rfftfreq(W)[None, :] * 2.0 * math.pi
    k2 = kx * kx + ky * ky

    # Strict 2px transparent guard margin + soft outer fade inside cell borders.
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    guard = np.ones((H, W), dtype=np.float32)
    guard[:2, :] = 0.0
    guard[-2:, :] = 0.0
    guard[:, :2] = 0.0
    guard[:, -2:] = 0.0
    edge_x = smoothstep(2.0, 7.0, xx) * (1.0 - smoothstep(W - 8.0, W - 3.0, xx))
    edge_y = smoothstep(2.0, 7.0, yy) * (1.0 - smoothstep(H - 8.0, H - 3.0, yy))
    border_mask = (guard * edge_x * edge_y).astype(np.float32)

    body_atlas = np.zeros((ROWS * H, COLS * W, 4), dtype=np.uint8)
    core_atlas = np.zeros((ROWS * H, COLS * W, 4), dtype=np.uint8)
    preview_cells = []

    for k in range(LOOP):
        u = k / float(LOOP)
        w = u * u * (3.0 - 2.0 * u)
        norm = math.sqrt((1.0 - w) ** 2 + w ** 2)
        tb = (((1.0 - w) * frames[k + LOOP] + w * frames[k]) / norm) * border_mask

        # --- Pass 1: TRANSPARENT body atlas ---
        # Crisp gaseous silhouette, dense luminous interior (~0.95..1.0) readable over bright MR rooms.
        alpha = (smoothstep(0.10, 0.36, tb) ** 0.82) * border_mask
        h = np.clip((tb - 0.08) / 1.02, 0.0, 1.0)
        # CRITICAL ANTI-BROWN-FRINGE RULE:
        # R = 255 EVERYWHERE (even where alpha == 0!) so GPU bilinear filtering NEVER bleeds black/brown!
        r_b = np.full((H, W), 255, dtype=np.uint8)
        g_b = np.clip(np.round(255.0 * (0.14 + 0.86 * (h ** 1.48))), 36, 255).astype(np.uint8)
        b_b = np.clip(np.round(255.0 * (0.01 + 0.84 * smoothstep(0.66, 0.98, h))), 3, 224).astype(np.uint8)
        a_b = np.clip(np.round(255.0 * alpha), 0, 255).astype(np.uint8)
        body_cell = np.stack([r_b, g_b, b_b, a_b], axis=-1)

        # --- Pass 2: ADD incandescent plasma core + bloom atlas ---
        hot = np.clip((tb - 0.44) / 0.64, 0.0, 1.0) ** 1.28
        halo_src = np.clip((tb - 0.24) / 0.84, 0.0, 1.0)
        halo = np.clip(fft_gaussian(halo_src.astype(np.float64), k2, 18.0), 0.0, 1.0).astype(np.float32)
        inten = np.clip(hot * 0.74 + halo * 0.34, 0.0, 1.0) * border_mask
        # Strictly (0,0,0,0) on borders for BlendingMode.ADD.
        r_c = np.clip(np.round(255.0 * inten), 0, 255).astype(np.uint8)
        g_c = np.clip(np.round(255.0 * inten * (0.55 + 0.45 * hot)), 0, 255).astype(np.uint8)
        b_c = np.clip(np.round(255.0 * inten * (0.10 + 0.72 * (hot ** 1.55))), 0, 255).astype(np.uint8)
        a_c = r_c
        core_cell = np.stack([r_c, g_c, b_c, a_c], axis=-1)

        col, row = k % COLS, k // COLS
        body_atlas[row * H:(row + 1) * H, col * W:(col + 1) * W] = body_cell
        core_atlas[row * H:(row + 1) * H, col * W:(col + 1) * W] = core_cell

        if k % 4 == 0:
            preview_cells.append((body_cell, core_cell))

    return body_atlas, core_atlas, preview_cells


def render_preview(preview_cells, body_atlas, out_path: Path):
    """Composite 8 sampled frames (including mirrored back flame + core) over light MR & dark sky."""
    n = len(preview_cells)
    canvas = np.zeros((2 * H, n * W, 4), dtype=np.uint8)
    bgs = [np.array([202, 196, 186], dtype=np.float32), np.array([20, 25, 36], dtype=np.float32)]

    for row_i, bg in enumerate(bgs):
        for i, (body, core) in enumerate(preview_cells):
            # Back flame mirrored +16 frames (index (i + n//2) % n) at 0.70 opacity
            back_body = preview_cells[(i + n // 2) % n][0][:, ::-1, :]
            img = np.broadcast_to(bg, (H, W, 3)).copy()
            # Composite backFlame (TRANSPARENT, 0.70)
            ab = (back_body[:, :, 3:4].astype(np.float32) / 255.0) * 0.70
            img = img * (1.0 - ab) + back_body[:, :, :3].astype(np.float32) * ab
            # Composite mainFlame (TRANSPARENT, 1.0)
            am = body[:, :, 3:4].astype(np.float32) / 255.0
            img = img * (1.0 - am) + body[:, :, :3].astype(np.float32) * am
            # Composite coreFlame (ADD, 0.55)
            img = np.clip(img + core[:, :, :3].astype(np.float32) * 0.55, 0.0, 255.0)
            canvas[row_i * H:(row_i + 1) * H, i * W:(i + 1) * W, :3] = img.astype(np.uint8)
            canvas[row_i * H:(row_i + 1) * H, i * W:(i + 1) * W, 3] = 255

    write_png_rgba(out_path, canvas)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path("app/src/main/assets/textures"))
    parser.add_argument("--preview", type=Path, default=None)
    args = parser.parse_args()

    frames = simulate()
    body_atlas, core_atlas, preview_cells = encode_atlases(frames)

    body_path = args.out / "fire_body_atlas.png"
    core_path = args.out / "fire_core_atlas.png"
    write_png_rgba(body_path, body_atlas)
    write_png_rgba(core_path, core_atlas)
    print(f"Wrote {body_path} ({body_path.stat().st_size:,} bytes) and {core_path} ({core_path.stat().st_size:,} bytes)")

    # Verify strict 2px transparent border on every cell.
    for row in range(ROWS):
        for col in range(COLS):
            bc = body_atlas[row * H:(row + 1) * H, col * W:(col + 1) * W]
            cc = core_atlas[row * H:(row + 1) * H, col * W:(col + 1) * W]
            assert bc[:2, :, 3].max() == 0 and bc[-2:, :, 3].max() == 0
            assert bc[:, :2, 3].max() == 0 and bc[:, -2:, 3].max() == 0
            assert bc[:, :, 0].min() == 255, "Body atlas R must stay 255 everywhere (zero dark fringe)"
            assert cc[:2].max() == 0 and cc[-2:].max() == 0
            assert cc[:, :2].max() == 0 and cc[:, -2:].max() == 0
    print("Verified 32/32 flipbook cells: strict 2px transparent guard + dilated pure fiery RGB.")

    if args.preview is not None:
        render_preview(preview_cells, body_atlas, args.preview)
        print(f"Wrote preview strip {args.preview}")


if __name__ == "__main__":
    main()
