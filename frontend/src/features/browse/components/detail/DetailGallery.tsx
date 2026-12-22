import {
  CarDetailGalleryGrid,
  CarDetailGalleryModal,
  LoadingBlock,
  type GalleryMediaItem,
} from '../../../../components/ryden';

const GALLERY_MODAL_ID = 'carDetailGalleryModal';
const GALLERY_CAROUSEL_ID = 'carDetailCarousel';

export interface DetailGalleryProps {
  mediaItems: GalleryMediaItem[];
  loading: boolean;
  vehicleLabel: string;
}

export default function DetailGallery({ mediaItems, loading, vehicleLabel }: DetailGalleryProps) {
  if (loading) {
    return (
      <div className="ry-gallery ry-gallery--loading">
        <LoadingBlock variant="inline" />
      </div>
    );
  }

  return (
    <>
      <CarDetailGalleryGrid modalId={GALLERY_MODAL_ID} mediaItems={mediaItems} />
      {mediaItems.length > 0 ? (
        <CarDetailGalleryModal
          modalId={GALLERY_MODAL_ID}
          carouselId={GALLERY_CAROUSEL_ID}
          mediaItems={mediaItems}
          vehicleLabel={vehicleLabel}
        />
      ) : null}
    </>
  );
}
