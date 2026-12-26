/**
 * Shared viewBox metrics for the Krypton Player wordmark in Permanent Marker font.
 * Keeps `StaticBrandSvg` and `EtherBrandRenderer` aligned 1-to-1 with zero layout shift.
 */
export const EMPTY_SCREEN_BRAND_VIEWBOX = '-3.4 -51.1 242.3 56.1';
export const EMPTY_SCREEN_BRAND_WIDTH = 156.7;
export const EMPTY_SCREEN_BRAND_HEIGHT = 36.3;

export const EMPTY_SCREEN_BRAND_PAD = 2.2;
export const EMPTY_SCREEN_BRAND_VB_X = -3.4 - EMPTY_SCREEN_BRAND_PAD;
export const EMPTY_SCREEN_BRAND_VB_Y = -51.1 - EMPTY_SCREEN_BRAND_PAD;
export const EMPTY_SCREEN_BRAND_VB_W = 242.3 + EMPTY_SCREEN_BRAND_PAD * 2;
export const EMPTY_SCREEN_BRAND_VB_H = 56.1 + EMPTY_SCREEN_BRAND_PAD * 2;
export const EMPTY_SCREEN_BRAND_ASPECT = EMPTY_SCREEN_BRAND_VB_W / EMPTY_SCREEN_BRAND_VB_H;
export const EMPTY_SCREEN_BRAND_PADDED_VIEWBOX = `${EMPTY_SCREEN_BRAND_VB_X} ${EMPTY_SCREEN_BRAND_VB_Y} ${EMPTY_SCREEN_BRAND_VB_W} ${EMPTY_SCREEN_BRAND_VB_H}`;
