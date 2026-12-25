import { memo } from "react";
import {
  EMPTY_SCREEN_BRAND_PADDED_VIEWBOX,
  EMPTY_SCREEN_BRAND_VB_H,
  EMPTY_SCREEN_BRAND_VB_W,
  EMPTY_SCREEN_BRAND_VB_X,
} from "../emptyScreenBrand";

export const BRAND_WORDMARK_TEXT = "KRYPTON";
export const BRAND_WORDMARK_FONT_FAMILY = "'Permanent Marker', cursive, sans-serif";
export const BRAND_WORDMARK_FONT_SIZE = 46;
export const BRAND_WORDMARK_X = EMPTY_SCREEN_BRAND_VB_X + EMPTY_SCREEN_BRAND_VB_W / 2;
export const BRAND_WORDMARK_Y = -12.5;
export const BRAND_WORDMARK_ACCENT_D =
  "M 36,-0.4 Q 118,-5.2 200,-2.6 C 202.2,-2.5 202.5,0.2 200.2,0.5 Q 118,-1.0 36.8,3.0 C 34.2,3.1 33.8,-0.3 36,-0.4 Z";

/**
 * Lightweight vector fallback / instant first-paint Krypton Player brand wordmark.
 * Dimensions and viewBox match `EtherBrandRenderer` 1-to-1 (`246.7 x 60.5`)
 * so the WebGL canvas takeover occurs with zero size or baseline shift.
 */
export const StaticBrandSvg = memo(function StaticBrandSvg() {
  return (
    <svg
      viewBox={EMPTY_SCREEN_BRAND_PADDED_VIEWBOX}
      width={EMPTY_SCREEN_BRAND_VB_W}
      height={EMPTY_SCREEN_BRAND_VB_H}
      role="img"
      aria-label="Krypton Player"
    >
      <text
        x={BRAND_WORDMARK_X}
        y={BRAND_WORDMARK_Y}
        textAnchor="middle"
        dominantBaseline="alphabetic"
        fontFamily={BRAND_WORDMARK_FONT_FAMILY}
        fontSize={BRAND_WORDMARK_FONT_SIZE}
        fontWeight="400"
        fill="currentColor"
      >
        {BRAND_WORDMARK_TEXT}
      </text>
      <path d={BRAND_WORDMARK_ACCENT_D} className="empty-screen__hyphen" />
    </svg>
  );
});
