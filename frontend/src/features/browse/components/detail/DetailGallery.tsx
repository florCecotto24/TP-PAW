import { useSearchParams } from 'react-router-dom';
import {
  CarDetailGalleryGrid,
  CarDetailGalleryModal,
  LoadingBlock,
  type GalleryMediaItem,
} from '../../../../components/ryden';

const GALLERY_MODAL_ID = 'carDetailGalleryModal';

export interface DetailGalleryProps {
  mediaItems: GalleryMediaItem[];
  loading: boolean;
  vehicleLabel: string;
}

export default function DetailGallery({ mediaItems, loading, vehicleLabel }: DetailGalleryProps) {
  const [searchParams, setSearchParams] = useSearchParams();
  const photoParam = searchParams.get('photo');
  const parsedPhoto = photoParam != null && /^\d+$/.test(photoParam) ? Number(photoParam) : null;
  const open =
    parsedPhoto != null &&
    mediaItems.length > 0 &&
    parsedPhoto >= 0 &&
    parsedPhoto < mediaItems.length;
  const activeIndex = open ? parsedPhoto : 0;

  const setPhoto = (index: number | null, replace: boolean) => {
    const next = new URLSearchParams(searchParams);
    if (index == null) next.delete('photo');
    else next.set('photo', String(index));
    setSearchParams(next, { replace });
  };

  if (loading) {
    return (
      <div className="ry-gallery ry-gallery--loading">
        <LoadingBlock variant="inline" />
      </div>
    );
  }

  return (
    <>
      <CarDetailGalleryGrid
        modalId={GALLERY_MODAL_ID}
        mediaItems={mediaItems}
        onOpenAtIndex={(index) => setPhoto(index, false)}
      />
      {mediaItems.length > 0 ? (
        <CarDetailGalleryModal
          open={open}
          activeIndex={activeIndex}
          onSelectIndex={(index) => setPhoto(index, true)}
          onClose={() => setPhoto(null, true)}
          mediaItems={mediaItems}
          vehicleLabel={vehicleLabel}
        />
      ) : null}
    </>
  );
}
