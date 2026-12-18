/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.extension.music.patches;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;

import app.morphe.extension.music.settings.Settings;
import app.morphe.extension.music.shared.VideoInformation;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Reshuffles the upcoming songs of a shuffled queue each time a new song starts playing.
 */
@SuppressWarnings("unused")
public final class ReshuffleQueuePatch {

    /**
     * Implemented by the queue manager during patching.
     */
    public interface QueueAccess {
        Executor patch_reshuffleExecutor();

        boolean patch_reshuffleIsLocal();

        List<?> patch_reshuffleItems();

        @Nullable
        String patch_reshuffleVideoId(Object item);

        void patch_reshuffleMove(int from, int to);

        void patch_reshuffleNotifyMove(Object item, @Nullable Object predecessor);
    }

    /** Ordinal of SHUFFLE_ALL in the app's shuffle state enum. */
    private static final int SHUFFLE_ALL_ORDINAL = 1;

    /** Lets the queue update its current track before its upcoming songs are read. */
    private static final long QUEUE_UPDATE_DELAY_MILLISECONDS = 500;

    @Nullable
    private static volatile QueueAccess queue;

    private static volatile boolean shuffleOn;

    private ReshuffleQueuePatch() {
    }

    /**
     * Injection point.
     */
    public static void setQueue(@Nullable QueueAccess access) {
        queue = access;
    }

    /**
     * Injection point.
     */
    public static void onShuffleStateChanged(Enum<?> state) {
        try {
            shuffleOn = state.ordinal() == SHUFFLE_ALL_ORDINAL;
        } catch (Exception ex) {
            Logger.printException(() -> "onShuffleStateChanged failure", ex);
        }
    }

    /**
     * Injection point.
     */
    public static void onVideoIdChanged(@Nullable String videoId) {
        try {
            if (!Settings.RESHUFFLE_QUEUE.get() || !shuffleOn
                    || videoId == null || videoId.isEmpty()) {
                return;
            }

            Utils.runOnMainThreadDelayed(() -> {
                if (!Settings.RESHUFFLE_QUEUE.get() || !shuffleOn
                        || !videoId.equals(VideoInformation.getVideoId())) {
                    return;
                }

                QueueAccess access = queue;
                if (access == null) return;
                access.patch_reshuffleExecutor().execute(() -> {
                    try {
                        if (access == queue && Settings.RESHUFFLE_QUEUE.get() && shuffleOn) {
                            reshuffle(access, videoId);
                        }
                    } catch (Exception ex) {
                        Logger.printException(() -> "reshuffle failure", ex);
                    }
                });
            }, QUEUE_UPDATE_DELAY_MILLISECONDS);
        } catch (Exception ex) {
            Logger.printException(() -> "onVideoIdChanged failure", ex);
        }
    }

    private static void reshuffle(QueueAccess access, String video) {
        if (!access.patch_reshuffleIsLocal()) return;

        List<?> items = access.patch_reshuffleItems();
        List<String> actual = readOrder(access, items);
        if (actual == null) return;

        final int currentIndex = actual.indexOf(video);
        if (currentIndex < 0 || currentIndex >= actual.size() - 2) return;

        List<String> desired = new ArrayList<>(actual);
        List<String> upcoming = new ArrayList<>(desired.subList(currentIndex + 1, desired.size()));
        List<String> originalUpcoming = new ArrayList<>(upcoming);
        for (int attempt = 0; attempt < 5; attempt++) {
            Collections.shuffle(upcoming);
            if (!upcoming.equals(originalUpcoming)) break;
        }
        if (upcoming.equals(originalUpcoming) && upcoming.size() >= 2) {
            Collections.rotate(upcoming, 1);
        }
        for (int i = 0; i < upcoming.size(); i++) {
            desired.set(currentIndex + 1 + i, upcoming.get(i));
        }
        if (desired.equals(actual)) return;

        Logger.printDebug(() -> "Reshuffling upcoming songs after: " + video);
        for (int i = 0, maxMoves = desired.size() * 2; i < maxMoves; i++) {
            List<?> currentItems = access.patch_reshuffleItems();
            List<String> currentOrder = readOrder(access, currentItems);
            if (currentOrder == null || !AlbumShuffleOrder.sameItems(currentOrder, desired)) return;

            int[] move = AlbumShuffleOrder.nextMove(currentOrder, desired, video);
            if (move == null) return;

            final int to = move[1];
            access.patch_reshuffleMove(move[0], to);
            List<?> movedItems = access.patch_reshuffleItems();
            access.patch_reshuffleNotifyMove(movedItems.get(to), to == 0 ? null : movedItems.get(to - 1));
        }
    }

    @Nullable
    private static List<String> readOrder(QueueAccess access, List<?> items) {
        final List<String> order = new ArrayList<>(items.size());
        for (Object item : items) {
            String id = access.patch_reshuffleVideoId(item);
            if (id == null) return null;
            order.add(id);
        }
        return order;
    }
}
