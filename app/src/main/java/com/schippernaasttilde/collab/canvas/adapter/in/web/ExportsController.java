package com.schippernaasttilde.collab.canvas.adapter.in.web;

import static com.schippernaasttilde.collab.canvas.adapter.in.web.CanvasProblems.valid;

import com.schippernaasttilde.collab.canvas.application.port.in.QueryExports;
import com.schippernaasttilde.collab.canvas.application.port.in.RequestExportUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.RequestExportUseCase.RequestExport;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.canvas.api.ExportsApi;
import com.schippernaasttilde.contracts.canvas.model.Export;
import com.schippernaasttilde.contracts.canvas.model.ExportFormat;
import com.schippernaasttilde.contracts.canvas.model.ExportRequest;
import com.schippernaasttilde.contracts.canvas.model.ExportStatus;
import com.schippernaasttilde.contracts.canvas.model.NewExport;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class ExportsController implements ExportsApi {

  private final QueryExports queries;
  private final RequestExportUseCase requestExport;

  ExportsController(QueryExports queries, RequestExportUseCase requestExport) {
    this.queries = queries;
    this.requestExport = requestExport;
  }

  @Override
  public ResponseEntity<ExportRequest> requestExport(UUID id, NewExport request) {
    var exportId =
        valid(
                RequestExport.validateThenCreate(
                    CurrentUser.get().id(),
                    id,
                    ExportView.Format.valueOf(request.getFormat().name()),
                    request.getPageId(),
                    request.getScale()))
            .flatMap(requestExport::handle)
            .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.accepted().body(new ExportRequest(exportId));
  }

  @Override
  public ResponseEntity<Export> getExport(UUID exportId) {
    var it =
        queries.export(CurrentUser.get().id(), exportId).getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.ok(
        new Export(
                it.id(),
                it.documentId(),
                it.snapshotVersion(),
                ExportFormat.valueOf(it.format().name()),
                ExportStatus.valueOf(it.status().name()),
                it.createdAt())
            .download(it.download() == null ? null : Links.body(it.download())));
  }
}
