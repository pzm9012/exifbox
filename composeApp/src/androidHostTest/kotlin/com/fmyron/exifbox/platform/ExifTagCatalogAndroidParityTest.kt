package com.fmyron.exifbox.platform

import androidx.exifinterface.media.ExifInterface
import com.fmyron.exifbox.domain.usecase.ExifTagCatalog
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Android 仓储现在直接用 ExifTagCatalog 的裸名读写标签。
 * androidx ExifInterface 的 TAG_* 是 `static final String` 编译期常量，
 * 在源码里引用会被编译期内联，因此本测试可在 host JVM 上运行（不触发 ExifInterface 类初始化），
 * 并锁死「目录裸名 == ExifInterface 常量值」这一前提——目录里打错的标签名会在测试期暴露。
 */
class ExifTagCatalogAndroidParityTest {

    @Test
    fun protectedAndReadOnlyCatalogMatchesExifInterfaceConstants() {
        assertEquals(
            setOf(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.TAG_COLOR_SPACE,
                ExifInterface.TAG_IMAGE_WIDTH,
                ExifInterface.TAG_IMAGE_LENGTH,
            ),
            ExifTagCatalog.PROTECTED_TAG_NAMES,
        )
        assertEquals(
            setOf(
                ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
                ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
                ExifInterface.TAG_OFFSET_TIME,
            ),
            ExifTagCatalog.READ_ONLY_TAG_NAMES,
        )
    }

    @Test
    fun gpsCatalogExactlyMatchesExifInterfaceGpsConstants() {
        assertEquals(
            setOf(
                ExifInterface.TAG_GPS_VERSION_ID,
                ExifInterface.TAG_GPS_LATITUDE,
                ExifInterface.TAG_GPS_LATITUDE_REF,
                ExifInterface.TAG_GPS_LONGITUDE,
                ExifInterface.TAG_GPS_LONGITUDE_REF,
                ExifInterface.TAG_GPS_ALTITUDE,
                ExifInterface.TAG_GPS_ALTITUDE_REF,
                ExifInterface.TAG_GPS_TIMESTAMP,
                ExifInterface.TAG_GPS_DATESTAMP,
                ExifInterface.TAG_GPS_SATELLITES,
                ExifInterface.TAG_GPS_STATUS,
                ExifInterface.TAG_GPS_MEASURE_MODE,
                ExifInterface.TAG_GPS_DOP,
                ExifInterface.TAG_GPS_SPEED_REF,
                ExifInterface.TAG_GPS_SPEED,
                ExifInterface.TAG_GPS_TRACK_REF,
                ExifInterface.TAG_GPS_TRACK,
                ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
                ExifInterface.TAG_GPS_IMG_DIRECTION,
                ExifInterface.TAG_GPS_MAP_DATUM,
                ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
                ExifInterface.TAG_GPS_DEST_LATITUDE,
                ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
                ExifInterface.TAG_GPS_DEST_LONGITUDE,
                ExifInterface.TAG_GPS_DEST_BEARING_REF,
                ExifInterface.TAG_GPS_DEST_BEARING,
                ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
                ExifInterface.TAG_GPS_DEST_DISTANCE,
                ExifInterface.TAG_GPS_DIFFERENTIAL,
                ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
                ExifInterface.TAG_GPS_PROCESSING_METHOD,
                ExifInterface.TAG_GPS_AREA_INFORMATION,
            ),
            ExifTagCatalog.GPS_TAG_NAMES,
        )
    }

    @Test
    fun timeAndDeviceCatalogsMatchExifInterfaceConstants() {
        assertEquals(
            setOf(
                ExifInterface.TAG_DATETIME_ORIGINAL,
                ExifInterface.TAG_DATETIME_DIGITIZED,
                ExifInterface.TAG_DATETIME,
                ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
                ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
                ExifInterface.TAG_OFFSET_TIME,
                ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
                ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
                ExifInterface.TAG_SUBSEC_TIME,
            ),
            ExifTagCatalog.TIME_TAG_NAMES,
        )
        assertEquals(
            setOf(
                ExifInterface.TAG_MAKE,
                ExifInterface.TAG_MODEL,
                ExifInterface.TAG_LENS_MAKE,
                ExifInterface.TAG_LENS_MODEL,
                ExifInterface.TAG_BODY_SERIAL_NUMBER,
                ExifInterface.TAG_LENS_SERIAL_NUMBER,
                ExifInterface.TAG_CAMERA_OWNER_NAME,
                ExifInterface.TAG_SOFTWARE,
                ExifInterface.TAG_ARTIST,
                ExifInterface.TAG_COPYRIGHT,
                ExifInterface.TAG_USER_COMMENT,
                ExifInterface.TAG_IMAGE_UNIQUE_ID,
            ),
            ExifTagCatalog.DEVICE_TAG_NAMES,
        )
    }
}
