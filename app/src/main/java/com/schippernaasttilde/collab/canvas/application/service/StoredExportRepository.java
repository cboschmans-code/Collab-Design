package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.ExportRecords;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.repository.ExportRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredExportRepository implements ExportRepository {

  private final ExportRecords records;

  StoredExportRepository(ExportRecords records) {
    this.records = records;
  }

  @Override
  public Optional<CanvasExport> findById(ExportId id) {
    return records.findById(id.value()).map(ExportRecordMapper::toDomain);
  }

  @Override
  public Optional<CanvasExport> findAndLock(ExportId id) {
    return records.findAndLock(id.value()).map(ExportRecordMapper::toDomain);
  }

  @Override
  public void save(CanvasExport export) {
    records.save(ExportRecordMapper.toRecord(export));
  }
}
