/** The image types the server stores (`Image#isImageContentType`). A phone's HEIC, a BMP or an SVG is rejected. */
export const IMAGE_CONTENT_TYPES: readonly string[] = ['image/jpeg', 'image/png', 'image/gif', 'image/webp'];

/** The same types, for the `accept` of a file input. */
export const IMAGE_ACCEPT = IMAGE_CONTENT_TYPES.join(',');
