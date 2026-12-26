package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.application.view.SignedLink;
import java.util.List;

/** Throws DependencyUnavailable when storage does not answer. Making links works without it. */
public interface ObjectStore {

  SignedLink thumbnail(String key);

  /**
   * @param fileName what the browser saves it as
   */
  SignedLink export(String key, String fileName);

  void deleteExports(List<String> keys);
}
