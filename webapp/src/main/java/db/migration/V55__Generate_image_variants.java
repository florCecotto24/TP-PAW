package db.migration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import ar.edu.itba.paw.models.domain.file.ImageSize;
import ar.edu.itba.paw.models.util.media.ImageResizer;

/**
 * Builds the reduced copies (V54 {@code image_variants}) of the images uploaded before they existed, so the
 * pictures already in the database stop being served at full size. New uploads get them in
 * {@code ImageServiceImpl.createImage}. Java and not SQL because resizing needs {@link ImageResizer}.
 *
 * Runs once, like any migration. Loads one image at a time to keep memory flat. Images with no applicable
 * size (already small, or a format ImageIO cannot decode, such as WebP or AVIF) get no rows and keep being
 * served whole.
 */
public class V55__Generate_image_variants extends BaseJavaMigration {

    private static final String SELECT_IDS =
            "SELECT i.id FROM images i WHERE i.content_type LIKE 'image/%' "
                    + "AND NOT EXISTS (SELECT 1 FROM image_variants v WHERE v.image_id = i.id) ORDER BY i.id";
    private static final String SELECT_BYTES = "SELECT byte_array FROM images WHERE id = ?";
    private static final String INSERT_VARIANT =
            "INSERT INTO image_variants (image_id, variant_size, content_type, byte_array) VALUES (?, ?, ?, ?)";

    @Override
    public void migrate(final Context context) throws SQLException {
        final Connection connection = context.getConnection();
        for (final long imageId : imageIds(connection)) {
            final byte[] original = bytesOf(connection, imageId);
            if (original == null) {
                continue;
            }
            insertVariants(connection, imageId, ImageResizer.variantsOf(original));
        }
    }

    private static List<Long> imageIds(final Connection connection) throws SQLException {
        final List<Long> ids = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(SELECT_IDS);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                ids.add(rows.getLong(1));
            }
        }
        return ids;
    }

    private static byte[] bytesOf(final Connection connection, final long imageId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT_BYTES)) {
            statement.setLong(1, imageId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? rows.getBytes(1) : null;
            }
        }
    }

    private static void insertVariants(
            final Connection connection,
            final long imageId,
            final Map<ImageSize, ImageResizer.Resized> variants) throws SQLException {
        if (variants.isEmpty()) {
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement(INSERT_VARIANT)) {
            for (final Map.Entry<ImageSize, ImageResizer.Resized> variant : variants.entrySet()) {
                statement.setLong(1, imageId);
                statement.setString(2, variant.getKey().name());
                statement.setString(3, variant.getValue().contentType());
                statement.setBytes(4, variant.getValue().data());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }
}
