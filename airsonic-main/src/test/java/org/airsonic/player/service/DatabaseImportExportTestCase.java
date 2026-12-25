package org.airsonic.player.service;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exports and imports a real database.
 */
@SpringBootTest
public class DatabaseImportExportTestCase {

    @TempDir
    private static Path home;

    @TempDir
    private Path work;

    @Autowired
    private DatabaseService databaseService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeAll
    public static void beforeAll() {
        System.setProperty("airsonic.home", home.toString());
    }

    @BeforeEach
    public void setup() {
        jdbcTemplate.update("delete from api_key");
        jdbcTemplate.update("insert into api_key (username, key_hash, name) values ('admin', 'hash', 'phone')");
    }

    private Path export(String name) throws Exception {
        Path exported = databaseService.exportDB().getParent();
        Path target = Files.createDirectory(work.resolve(name));
        try (Stream<Path> files = Files.list(exported)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".xml")).toList()) {
                Files.copy(file, target.resolve(file.getFileName()));
            }
        }
        databaseService.cleanup(exported);
        return target;
    }

    private void copy(Path from, Path to) throws Exception {
        Files.createDirectory(to);
        try (Stream<Path> files = Files.list(from)) {
            for (Path file : files.toList()) {
                Files.copy(file, to.resolve(file.getFileName()));
            }
        }
    }

    private List<String> apiKeys() {
        return jdbcTemplate.queryForList("select name from api_key", String.class);
    }

    private int users() {
        return jdbcTemplate.queryForObject("select count(*) from users", Integer.class);
    }

    @Test
    public void sameExportCanBeImportedTwice() throws Exception {
        int users = users();
        assertTrue(users > 0);
        Path first = export("first");
        Path second = work.resolve("second");
        copy(first, second);

        for (Path dir : List.of(first, second)) {
            databaseService.importDB(dir);
            assertFalse(Files.exists(dir), "the files of a successful import are removed");
            assertEquals(users, users());
            assertEquals(List.of("phone"), apiKeys());
        }
    }

    @Test
    public void failedImportLeavesPreviousData() throws Exception {
        int users = users();
        Path dir = export("broken");
        Files.writeString(dir.resolve("4.xml"), "this is not a change log");

        databaseService.importDB(dir);

        assertEquals(users, users());
        assertEquals(List.of("phone"), apiKeys());
        assertTrue(Files.exists(dir.resolve("0.xml")), "the files of a failed import are kept");
    }
}
