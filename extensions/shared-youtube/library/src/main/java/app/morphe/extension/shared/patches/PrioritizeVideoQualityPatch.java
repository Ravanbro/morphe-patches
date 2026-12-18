/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.extension.shared.patches;


import java.util.List;
import java.util.stream.Collectors;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.patches.VideoFormat.FormatInterface;
import app.morphe.extension.shared.settings.SharedYouTubeSettings;

@SuppressWarnings("unused")
public final class PrioritizeVideoQualityPatch {
    /**
     * Generally, 'height', 'qualityLabel', and 'qualityOrdinal' have consistent values.
     * e.g. height: 240, qualityLabel: 240p, qualityOrdinal: QUALITY_ORDINAL_240P
     * <p>
     * Sometimes, they may have inconsistent values.
     * e.g. height: 288, qualityLabel: 240p, qualityOrdinal: QUALITY_ORDINAL_360P
     * In YouTube, these video formats are fixed by {@code VideoInformation.fixVideoQualityResolution}.
     * <p>
     * If AVC is the only available video codec and only inconsistent values exist, SABR playback is not starting.
     * See: <a href="https://github.com/MorpheApp/morphe-patches/issues/2713">morphe-patches#2713</a>.
     */
    private static final List<Integer> AVAILABLE_FORMAT_HEIGHT = List.of(
            // YouTube mobile app does not support 4320p.
            // 4320,
            2160, 1440, 1080, 720,
            480, 360, 240, 144
    );

    private static final boolean PRIORITIZE_VIDEO_QUALITY = SharedYouTubeSettings.PRIORITIZE_VIDEO_QUALITY.get();

    /** Lowest preferred codec height that counts as acceptable without falling back to H.264. */
    private static final int MINIMUM_PREFERRED_HEIGHT = 720;

    public enum CodecPriority {
        DEFAULT,
        AV1_NO_FALLBACK,
        AV1_FALLBACK,
        HIGHEST_RESOLUTION_NO_FALLBACK,
        HIGHEST_RESOLUTION_FALLBACK
    }

    /**
     * Injection point.
     * <p>
     * Some videos have the following video codecs:
     * 1. 1080p AVC
     * 2. 720p AVC
     * 3. 360p VP9
     * <p>
     * If the device supports VP9, 1080p AVC and 720p AVC are ignored,
     * and 360p VP9 is used as the highest video quality.
     * This is the intended behavior of YouTube,
     * which is why the video quality flyout menu is unavailable for some videos.
     * <p>
     * Although VP9 is a more advanced codec than AVC, using 1080p AVC is better than using 360p VP9.
     * <p>
     * This function removes all VP9 codecs if the highest resolution video codec is AVC.
     */
    public static List<FormatInterface> prioritizeVideoQuality(String videoId, List<FormatInterface> adaptiveFormats) {
        List<FormatInterface> formats = prioritizeCodecs(videoId, adaptiveFormats);
        if (PRIORITIZE_VIDEO_QUALITY) {
            try {
                int maxHeightAVC = -1;
                int maxHeightVP9 = -1;
                // Largest size of each codec, also of the formats whose size is not a quality,
                // such as 1078x1920 of a Short that is shown as 1080p.
                int largestHeightAVC = -1;
                int largestHeightVP9 = -1;
                for (FormatInterface format : formats) {
                    String mimeType = format.patch_getMimeType();
                    if (mimeType == null || !mimeType.contains("video")) {
                        continue;
                    }
                    // The quality is the short side of the video, which is the width of a vertical video
                    // such as a Short (1080p is 1080x1920).
                    final int width = format.patch_getWidth();
                    final int height = format.patch_getHeight();
                    final int quality = width > 0 && width < height ? width : height;
                    final boolean isAVC = mimeType.contains("avc");
                    final boolean isVP9 = !isAVC && mimeType.contains("vp9");
                    if (isAVC) {
                        largestHeightAVC = Math.max(largestHeightAVC, quality);
                    } else if (isVP9) {
                        largestHeightVP9 = Math.max(largestHeightVP9, quality);
                    }
                    if (!AVAILABLE_FORMAT_HEIGHT.contains(quality)) {
                        continue;
                    }
                    if (isAVC) {
                        maxHeightAVC = Math.max(maxHeightAVC, quality);
                    } else if (isVP9) {
                        maxHeightVP9 = Math.max(maxHeightVP9, quality);
                    }
                    if (maxHeightAVC != -1 && maxHeightVP9 != -1) {
                        break;
                    }
                }

                final int finalMaxHeightAVC = maxHeightAVC;
                final int finalMaxHeightVP = maxHeightVP9;
                // The qualities of the codecs are compared only if the largest format of each codec has the size
                // of a quality. Otherwise, the VP9 formats of the best quality can be removed, such as a Short whose
                // formats of 1080p and 720p are 1078x1920 and 718x1280, and the video does not play
                // if YouTube selected one of them.
                final boolean shouldRemoveVP9 = finalMaxHeightVP > -1 && finalMaxHeightVP < finalMaxHeightAVC
                        && largestHeightAVC == finalMaxHeightAVC && largestHeightVP9 == finalMaxHeightVP;
                Logger.printDebug(() -> "videoId: " + videoId + ", maxHeightAVC: " + finalMaxHeightAVC +
                        ", maxHeightVP9: " + finalMaxHeightVP + ", shouldRemoveVP9: " + shouldRemoveVP9);

                if (shouldRemoveVP9) {
                    return formats.stream()
                            .filter(format -> {
                                String mimeType = format.patch_getMimeType();
                                return mimeType == null || !mimeType.contains("video") || !mimeType.contains("vp9");
                            })
                            .collect(Collectors.toList());
                }
            } catch (Exception ex) {
                Logger.printException(() -> "Failed to sort adaptive formats", ex);
            }
        }

        return formats;
    }

    private static List<FormatInterface> prioritizeCodecs(String videoId, List<FormatInterface> adaptiveFormats) {
        try {
            final CodecPriority priority = SharedYouTubeSettings.VIDEO_CODEC_PRIORITY.get();
            if (priority == CodecPriority.DEFAULT) {
                return adaptiveFormats;
            }

            int maxAv1 = -1;
            int maxVp9 = -1;
            for (FormatInterface format : adaptiveFormats) {
                if (!isVideo(format)) continue;
                final String mimeType = format.patch_getMimeType();
                final int height = qualityOf(format);
                if (isAv1(mimeType)) {
                    maxAv1 = Math.max(maxAv1, height);
                } else if (isVp9(mimeType)) {
                    maxVp9 = Math.max(maxVp9, height);
                }
            }

            final boolean av1Priority = priority == CodecPriority.AV1_NO_FALLBACK
                    || priority == CodecPriority.AV1_FALLBACK;
            final boolean fallback = priority == CodecPriority.AV1_FALLBACK
                    || priority == CodecPriority.HIGHEST_RESOLUTION_FALLBACK;
            final int maxPreferred = Math.max(maxAv1, maxVp9);
            if (maxPreferred <= 0) {
                return adaptiveFormats;
            }
            if (fallback && maxPreferred < MINIMUM_PREFERRED_HEIGHT) {
                return adaptiveFormats;
            }

            final int targetHeight;
            final boolean targetAv1;
            if (av1Priority) {
                targetAv1 = fallback ? maxAv1 >= MINIMUM_PREFERRED_HEIGHT : maxAv1 > 0;
                if (!targetAv1 && maxVp9 <= 0) {
                    return adaptiveFormats;
                }
                targetHeight = targetAv1 ? maxAv1 : maxVp9;
            } else {
                targetHeight = maxPreferred;
                targetAv1 = maxAv1 == maxPreferred;
            }

            final int finalTargetHeight = targetHeight;
            final boolean finalTargetAv1 = targetAv1;
            Logger.printDebug(() -> "videoId: " + videoId + ", codec priority: " + priority
                    + ", targetAv1: " + finalTargetAv1 + ", targetHeight: " + finalTargetHeight
                    + ", maxAv1: " + maxAv1 + ", maxVp9: " + maxVp9);
            return adaptiveFormats.stream()
                    .filter(format -> {
                        if (!isVideo(format)) return true;
                        final String mimeType = format.patch_getMimeType();
                        final boolean matchesCodec = finalTargetAv1 ? isAv1(mimeType) : isVp9(mimeType);
                        if (!matchesCodec) return false;
                        return av1Priority || qualityOf(format) == finalTargetHeight;
                    })
                    .collect(Collectors.toList());
        } catch (Exception ex) {
            Logger.printException(() -> "Failed to prioritize codecs", ex);
            return adaptiveFormats;
        }
    }

    private static boolean isVideo(FormatInterface format) {
        final String mimeType = format.patch_getMimeType();
        return mimeType != null && mimeType.contains("video");
    }

    private static boolean isAv1(String mimeType) {
        return mimeType != null && (mimeType.contains("av01") || mimeType.contains("av1"));
    }

    private static boolean isVp9(String mimeType) {
        return mimeType != null && (mimeType.contains("vp9") || mimeType.contains("vp09"));
    }

    private static int qualityOf(FormatInterface format) {
        final int width = format.patch_getWidth();
        final int height = format.patch_getHeight();
        return width > 0 && width < height ? width : height;
    }
}
