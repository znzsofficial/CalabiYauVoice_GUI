export type LightboxImage = { full: string; size?: number };

/** Freeze the download metadata with the preview, before lazy loading or a result refresh. */
export function lightboxSequence(
  src: string, categoryImage: LightboxImage | undefined,
  results: readonly { image?: LightboxImage | null }[], browse: boolean,
): { images: LightboxImage[]; index: number } {
  if (categoryImage) return { images: [categoryImage], index: 0 };
  const images = results.flatMap(({ image }) => image ? [{ full: image.full, size: image.size }] : []);
  const index = images.findIndex(image => image.full === src);
  if (browse && index >= 0) return { images, index };
  return { images: [{ full: src, size: images[index]?.size }], index: 0 };
}
