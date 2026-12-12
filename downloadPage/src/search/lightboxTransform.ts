/** Keep the point under the initial gesture center under the moving center. */
export function lightboxOffset(
  offset: number, start: number, end: number, ratio: number,
  scaledImageSize: number, viewportSize: number,
): number {
  if (scaledImageSize <= viewportSize) return 0;
  const limit = (scaledImageSize - viewportSize) / 2;
  return Math.max(-limit, Math.min(limit, end + (offset - start) * ratio));
}
