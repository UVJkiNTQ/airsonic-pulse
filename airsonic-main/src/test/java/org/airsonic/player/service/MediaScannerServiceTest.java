package org.airsonic.player.service;



import org.airsonic.player.TestCaseUtils;
import org.airsonic.player.config.AirsonicScanConfig;
import org.airsonic.player.domain.MusicFolder;
import org.airsonic.player.domain.MusicFolder.Type;
import org.airsonic.player.repository.MusicFolderRepository;
import org.airsonic.player.service.search.IndexManager;
import org.airsonic.player.util.FixtureTableGuardExtension;
import org.airsonic.player.util.MusicFolderTestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@TestPropertySource(properties = {
    "airsonic.cue.enabled=true",
    "airsonic.scan.parallelism=1"
})
@SpringBootTest
@ExtendWith(FixtureTableGuardExtension.class)
public class MediaScannerServiceTest {

    @Autowired
    private MediaScannerService mediaScannerService;

    @MockitoSpyBean
    private MediaFileService mediaFileService;

    @MockitoSpyBean
    private SettingsService settingsService;

    @MockitoSpyBean
    private IndexManager indexManager;

    @MockitoSpyBean
    private AirsonicScanConfig scanConfig;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MediaFolderService mediaFolderService;

    @Autowired
    private MusicFolderRepository musicFolderRepository;

    @TempDir
    private static Path tempDir;

    @BeforeAll
    public static void setUp() {
        System.setProperty("airsonic.home", tempDir.toString());
    }

    private List<MusicFolder> testFolders = new ArrayList<>();

    @BeforeEach
    public void setup() {
        jdbcTemplate.execute("DELETE FROM media_file");
        jdbcTemplate.execute("DELETE FROM album");
        jdbcTemplate.execute("DELETE FROM artist");
        TestCaseUtils.waitForScanFinish(mediaScannerService);
        mediaFolderService.clearMediaFileCache();
        mediaFolderService.clearMusicFolderCache();
        Mockito.reset(indexManager);
    }

    @AfterEach
    public void cleanup() {
        // artist/album rows have no FK to music_folder; delete the scan's rows for this
        // class's folder ids before the folders themselves (#266).
        MusicFolderTestData.deleteScannedArtistsAndAlbums(jdbcTemplate, testFolders);
        musicFolderRepository.deleteAll(testFolders);
        testFolders = new ArrayList<>();
    }

    /** A timed-out scan keeps working in the background and blocks the next one until it has ended. */
    @AfterEach
    public void waitForTimedOutScan() {
        ((CompletableFuture<?>) ReflectionTestUtils.getField(mediaScannerService, "lastScan"))
                .orTimeout(60, TimeUnit.SECONDS).join();
    }

    @Test
    public void testMusicFullScanTimeOut() {
        when(settingsService.getFullScan()).thenReturn(true);
        when(settingsService.getIgnoreSymLinks()).thenReturn(false);
        when(scanConfig.getFullTimeout()).thenReturn(1);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            Thread.sleep(10000);
            return null;
        }).when(mediaFileService).setMemoryCacheEnabled(anyBoolean());

        // Add the "loop" folder to the database
        Path musicFolderFile = MusicFolderTestData.resolveMusicLoopFolderPath();
        MusicFolder musicFolder = new MusicFolder(musicFolderFile, "loop", Type.MEDIA, true, Instant.now().truncatedTo(ChronoUnit.MICROS));
        musicFolderRepository.save(musicFolder);
        testFolders.add(musicFolder);
        long start = System.currentTimeMillis();
        TestCaseUtils.execScan(mediaScannerService);
        long end = System.currentTimeMillis();
        // Test that the scan time out is respected
        assertTrue(end - start < 10000);
        verify(indexManager).stopIndexing(any());

        // the timed-out scan is still running, so another one must not start
        mediaScannerService.scanLibrary();
        assertFalse(mediaScannerService.isScanning());
    }

    @Test
    public void testMusicScanTimeOut() {
        when(settingsService.getFullScan()).thenReturn(false);
        when(settingsService.getIgnoreSymLinks()).thenReturn(false);
        when(scanConfig.getTimeout()).thenReturn(1);
        doAnswer(invocation -> {
            invocation.callRealMethod();
            Thread.sleep(10000);
            return null;
        }).when(mediaFileService).setMemoryCacheEnabled(anyBoolean());

        // Add the "loop" folder to the database
        Path musicFolderFile = MusicFolderTestData.resolveMusicLoopFolderPath();
        MusicFolder musicFolder = new MusicFolder(musicFolderFile, "loop", Type.MEDIA, true, Instant.now().truncatedTo(ChronoUnit.MICROS));
        musicFolderRepository.save(musicFolder);
        testFolders.add(musicFolder);
        long start = System.currentTimeMillis();
        TestCaseUtils.execScan(mediaScannerService);
        long end = System.currentTimeMillis();
        // Test that the scan time out is respected
        assertTrue(end - start < 10000);
        verify(indexManager).stopIndexing(any());
    }
}
