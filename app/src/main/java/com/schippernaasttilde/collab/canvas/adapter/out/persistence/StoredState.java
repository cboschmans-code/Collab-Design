package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Reads a state one megabyte at a time, because the JDBC driver would load all of it at once. A
 * stored state never changes, so no transaction is needed. Its column is not compressed, which lets
 * PostgreSQL read just the part that is asked for.
 */
class StoredState extends InputStream {

  private static final int CHUNK = 1_048_576;

  private final JdbcClient jdbc;
  private final UUID documentId;
  private final long version;
  private final long size;
  private byte[] chunk = {};
  private int position;
  private long loaded;

  StoredState(JdbcClient jdbc, UUID documentId, long version, long size) {
    this.jdbc = jdbc;
    this.documentId = documentId;
    this.version = version;
    this.size = size;
  }

  @Override
  public int read() throws IOException {
    return fill() ? chunk[position++] & 0xff : -1;
  }

  @Override
  public int read(byte[] target, int offset, int length) throws IOException {
    if (length == 0) {
      return 0;
    }
    if (!fill()) {
      return -1;
    }
    var count = Math.min(length, chunk.length - position);
    System.arraycopy(chunk, position, target, offset, count);
    position += count;
    return count;
  }

  private boolean fill() throws IOException {
    if (position < chunk.length) {
      return true;
    }
    if (loaded >= size) {
      return false;
    }
    // Gone when a retention run or a purge came in between. Then the download has to fail.
    chunk =
        jdbc.sql(
                """
                select substring(state from :start for :length) from canvas.snapshots
                where document_id = :document and version = :version
                """)
            .param("start", (int) loaded + 1)
            .param("length", CHUNK)
            .param("document", documentId)
            .param("version", version)
            .query(byte[].class)
            .optional()
            .filter(it -> it.length > 0)
            .orElseThrow(() -> new IOException("The version is gone"));
    loaded += chunk.length;
    position = 0;
    return true;
  }
}
