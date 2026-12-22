package com.growthclub.media;

import com.growthclub.common.ApiException;
import org.springframework.stereotype.Component;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

@Component
public class DatabaseMutex {
  private final DataSource dataSource;
  public DatabaseMutex(DataSource dataSource) { this.dataSource = dataSource; }

  // Connection-scoped MySQL locks protect filesystem operations without holding row transactions.
  public Lock acquire(String name, int seconds) {
    Connection connection = null;
    try {
      connection = dataSource.getConnection();
      String key;
      try (var sql = connection.prepareStatement("SELECT CONCAT(LEFT(DATABASE(),12), ':', LEFT(?,50))")) {
        sql.setString(1, name);
        try (var result = sql.executeQuery()) { result.next(); key = result.getString(1); }
      }
      try (var sql = connection.prepareStatement("SELECT GET_LOCK(?,?)")) {
        sql.setString(1, key); sql.setInt(2, seconds);
        try (var result = sql.executeQuery()) {
          if (!result.next() || result.getInt(1) != 1) {
            connection.close();
            throw new ApiException(409, "media_busy", "资源正在处理中，请稍后重试。");
          }
        }
      }
      return new Lock(connection, key);
    } catch (SQLException e) {
      if (connection != null) try { connection.close(); } catch (SQLException ignored) {}
      throw new IllegalStateException("Could not acquire media lock", e);
    }
  }

  public static final class Lock implements AutoCloseable {
    private final Connection connection;
    private final String key;
    Lock(Connection connection, String key) { this.connection = connection; this.key = key; }
    public void check() {
      try (var sql = connection.prepareStatement("SELECT IS_USED_LOCK(?)=CONNECTION_ID()")) {
        sql.setString(1, key);
        try (var result = sql.executeQuery()) {
          if (!result.next() || !result.getBoolean(1)) throw new IllegalStateException("Media lock lost");
        }
      } catch (SQLException e) { throw new IllegalStateException("Media lock lost", e); }
    }
    @Override public void close() {
      try {
        try (var sql = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) { sql.setString(1, key); sql.execute(); }
      } catch (SQLException ignored) {
        try { connection.abort(Runnable::run); } catch (SQLException alsoIgnored) {}
      } finally { try { connection.close(); } catch (SQLException ignored) {} }
    }
  }
}
