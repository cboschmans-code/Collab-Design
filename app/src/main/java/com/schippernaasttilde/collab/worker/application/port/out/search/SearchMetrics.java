package com.schippernaasttilde.collab.worker.application.port.out.search;

import java.util.function.Supplier;

public interface SearchMetrics {

  <T> T measure(Supplier<T> search);
}
