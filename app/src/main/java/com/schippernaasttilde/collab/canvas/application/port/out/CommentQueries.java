package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import java.util.List;
import java.util.UUID;

public interface CommentQueries {

  /** Without what is deleted, oldest first. See ManageComments. */
  List<CommentThreadView> threads(UUID documentId, Boolean resolved, UUID after, int limit);
}
