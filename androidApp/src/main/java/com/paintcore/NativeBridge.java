package com.paintcore;

/**
 * Low-level JNI declarations backed by {@code libpaint_core.so} (Android)
 * or {@code paint_core.dll} / {@code libpaint_core.so} (desktop JVM tests).
 *
 * <p>All methods return a UTF-8 JSON envelope:
 * {@code {"ok": true, "data": ...}} or {@code {"ok": false, "error": {"code": "...", "message": "..."}}}.
 */
public final class NativeBridge {
    static {
        System.loadLibrary("paint_core");
    }

    private NativeBridge() {}

    public static native long nativeCreate(
            String baseUrl,
            String clientVersion,
            String language,
            String region
    );

    /** Initializes native audio with the Android application context before opening a player. */
    public static native boolean nativeInitializeAndroidContext(Object applicationContext);

    public static native void nativeDestroy(long handle);

    public static native String nativeOpenPlayer(long handle);

    public static native String nativeOpenOfflinePlayer(
            long handle,
            String directory,
            long maxBytes
    );

    public static native String nativeClosePlayer(long handle);

    public static native String nativeSearchSongs(long handle, String query);

    public static native String nativeSearchCatalog(long handle, String query, String category);

    public static native String nativeSearchSuggestions(long handle, String prefix);

    public static native String nativePublicHomeFeed(long handle);

    public static native String nativePublicHomeFeedRich(long handle);

    public static native String nativeAlbum(long handle, String browseId);

    public static native String nativeArtist(long handle, String browseId);

    public static native String nativePlaylist(long handle, String playlistId);
    public static native String nativeNextPlaylistPage(long handle, String continuation);

    public static native String nativePlayLocalFile(
            long handle,
            String path,
            String videoId,
            String title,
            String artist
    );

    public static native String nativeEnqueueLocalFile(
            long handle,
            String path,
            String videoId,
            String title,
            String artist
    );

    public static native String nativePlayById(long handle, String videoId);

    public static native String nativeEnqueue(long handle, String videoId);

    public static native String nativePlayNext(long handle, String videoId);

    public static native String nativeRemoveQueued(long handle, long entryId);

    public static native String nativeMoveQueued(long handle, long entryId, long beforeEntryId);

    public static native String nativePause(long handle);

    public static native String nativeResume(long handle);

    public static native String nativeStop(long handle);

    public static native String nativeSkip(long handle);

    public static native String nativePrevious(long handle);

    public static native String nativeSeekMs(long handle, long positionMs);

    public static native String nativeSetVolume(long handle, double volume);

    public static native String nativeSetRepeatMode(long handle, String mode);

    public static native String nativeSetShuffle(long handle, boolean enabled);

    public static native String nativeSetAutoplay(long handle, boolean enabled);

    public static native String nativeSetRadioMix(long handle, String mixId);

    public static native String nativeConfigureJscCacheDir(String directory);

    public static native String nativeConfigureAudioCache(String directory, boolean enabled, long maxBytes);

    public static native String nativeConfigureNetwork(String proxyMode, String proxyUrl, String dohProvider);

    public static native String nativeResetNetworkClients();

    public static native String nativeConfigureUserSources(boolean enabled, String sourcesJson);

    public static native String nativeListUserSources();

    public static native String nativeProbeUserSource(String url);

    public static native String nativeTakeRotatedCookie(long handle);

    public static native String nativeSetPlaybackSpeed(long handle, double speed);

    public static native String nativeSetPreservePitch(long handle, boolean enabled);

    public static native String nativeSetPitchSemitones(long handle, int semitones);

    public static native String nativeSponsorBlockSegments(String videoId);

    public static native String nativeWatchInfo(String videoId);

    public static native String nativeSetNormalization(long handle, boolean enabled);

    public static native String nativeSetEqualizerPreset(long handle, String preset);

    public static native String nativeSetCrossfadeMs(long handle, long durationMs);

    public static native String nativeSnapshot(long handle);

    public static native String nativePollEvents(long handle);

    // --- Authenticated Session & Account Endpoints ---

    public static native String nativeActivateSession(
            long handle,
            String accountId,
            String cookie,
            long expiresAtEpochMs,
            int sessionIndex,
            String pageId
    );

    public static native String nativeSignOut(long handle);

    public static native String nativeSessionStatus(long handle);

    public static native String nativeSetSessionVisitorData(long handle, String visitorData);

    public static native String nativeRotateCookies(long handle, boolean force);

    public static native String nativeAccountChannels(long handle);

    public static native String nativeAccountProfile(long handle);

    public static native String nativeSwitchChannel(long handle, String pageId);

    public static native String nativeAuthenticatedHomeFeed(long handle);

    public static native String nativeAuthenticatedHomeFeedFiltered(
            long handle,
            String params,
            String mode,
            boolean forceRefresh,
            long seed
    );

    public static native String nativeAuthenticatedHomeFeedNextPage(
            long handle,
            String continuation
    );

    public static native String nativeSetSpeedDialPins(long handle, String idsJson);

    public static native String nativeFavoriteTracks(long handle, String continuation);

    public static native String nativeSetFavorite(long handle, String videoId, boolean saved);

    public static native String nativeSavedPlaylists(long handle);

    public static native String nativeEditablePlaylists(long handle, String videoId);

    public static native String nativeCreatePlaylist(long handle, String title);

    public static native String nativeRenamePlaylist(long handle, String playlistId, String title);

    public static native String nativeDeletePlaylist(long handle, String playlistId);

    public static native String nativeAddTrackToPlaylist(long handle, String playlistId, String videoId);

    public static native String nativeRemovePlaylistEntry(
            long handle,
            String playlistId,
            String videoId,
            String entryId
    );

    public static native String nativeLibraryCollection(long handle, String kind, long cursorId);

    public static native String nativePlaybackHistory(long handle, String continuation);

    public static native String nativePersonalRadio(long handle, String seedVideoId, long cursorId);

    // --- Extended Audio, Version Switch, Lyrics & Offline ---

    public static native String nativeSetEqualizer10(long handle, String bandsJson);

    public static native String nativeSetSkipSilence(long handle, boolean enabled);

    public static native String nativeSetAbRepeatMs(long handle, long startMs, long endMs);

    public static native String nativeSetSmartShuffle(long handle, boolean enabled);

    public static native String nativeSwitchVersion(
            long handle,
            String currentVideoId,
            String counterpartVideoId,
            String counterpartKind,
            long offsetMs,
            boolean hasOffset
    );

    public static native String nativeLyricsWithFallback(
            long handle,
            String videoId,
            String title,
            String artist,
            String album,
            long durationSeconds,
            boolean romanize
    );

    public static native String nativeOpenLyricsOffsetStore(long handle, String filePath);

    public static native String nativeSetLyricOffset(long handle, String videoId, long offsetMs);

    public static native String nativeGetLyricOffset(long handle, String videoId);

    public static native String nativeOpenOfflineStore(long handle, String directory, long maxBytes);

    public static native String nativeEnqueueDownload(
            long handle,
            String mediaId,
            String url,
            String title,
            String quality,
            boolean allowOpus,
            boolean automatic
    );

    public static native String nativePauseDownload(long handle, String mediaId);

    public static native String nativeResumeDownload(long handle, String mediaId);

    public static native String nativeCancelDownload(long handle, String mediaId);

    public static native String nativeRetryDownload(long handle, String mediaId);

    public static native String nativeRemoveDownload(long handle, String mediaId);

    public static native String nativeDownloadsSnapshot(long handle);

    public static native String nativePollDownloadEvents(long handle);

    public static native String nativeListOfflineMedia(long handle);

    public static native String nativeExportOfflineCollection(
            long handle,
            String outputDir,
            String title,
            String itemsJson,
            String format
    );
}
