package org.airsonic.player.dao;

import org.airsonic.player.util.LambdaUtils.ThrowingBiFunction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.function.Consumer;

@Repository
public class DatabaseDao {
    @Autowired
    private JdbcTemplate jdbcTemplate;

    public boolean exportDB(Path tempWorkingDir, ThrowingBiFunction<Path, Connection, Boolean, Exception> exportFunction) throws Exception {
        try (Connection con = jdbcTemplate.getDataSource().getConnection()) {
            return exportFunction.apply(tempWorkingDir, con);
        }
    }

    public void importDB(Consumer<Connection> importFunction) {
        try (Connection con = jdbcTemplate.getDataSource().getConnection()) {
            importFunction.accept(con);
        } catch (SQLException e) {
            throw new IllegalStateException("DB import failed", e);
        }
    }
}
