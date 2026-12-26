package com.schippernaasttilde.collab.worker.adapter.out.render;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.CanvasRenderer;
import com.schippernaasttilde.collab.worker.config.WorkerProperties;
import com.schippernaasttilde.collab.worker.domain.model.canvasrender.RequestedExport;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.observation.transport.RequestReplySenderContext;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodySubscribers;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** The API of canvas-render is described in the Worker doc. */
@Component
@Profile("worker")
class HttpCanvasRenderer implements CanvasRenderer {

  private static final Logger LOG = LoggerFactory.getLogger(HttpCanvasRenderer.class);
  private static final String SERVICE = "canvas-render";

  /** This canvas can never be drawn. Any other error is a fault that someone has to hear of. */
  private static final int IMPOSSIBLE = 422;

  private static final Duration CONNECT = Duration.ofSeconds(5);

  /** It stops after 30 seconds itself, but others may be before us. */
  private static final Duration ANSWER = Duration.ofMinutes(2);

  /** Leaves out what is null. The snapshot becomes base64. */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private record Body(
      byte[] snapshot,
      String format,
      String pageId,
      Double scale,
      Frame frame,
      Map<UUID, URI> assetUrls) {}

  private record Frame(int width, int height) {}

  /**
   * @param refusal null when the file is there
   */
  private record Answer(String refusal) {}

  private final HttpClient http =
      HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(CONNECT).build();
  private final URI address;
  private final JsonMapper json;
  private final ObservationRegistry observations;

  HttpCanvasRenderer(
      WorkerProperties properties, JsonMapper json, ObservationRegistry observations) {
    this.address = properties.canvasRenderUrl().resolve("/render");
    this.json = json;
    this.observations = observations;
  }

  @Override
  public boolean drawOverview(Drawing it, int width, int height, Path to) {
    var frame = new Frame(width, height);
    return draw(new Body(it.state(), "png", null, null, frame, it.pictures()), to);
  }

  @Override
  public boolean drawPage(
      Drawing it, RequestedExport.Format format, String pageId, double scale, Path to) {
    return draw(new Body(it.state(), format.extension(), pageId, scale, null, it.pictures()), to);
  }

  private boolean draw(Body body, Path to) {
    var request =
        HttpRequest.newBuilder(address)
            .timeout(ANSWER)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)));
    // Adds the header with which canvas-render goes on with our trace.
    var call =
        new RequestReplySenderContext<HttpRequest.Builder, Void>(
            (it, name, value) -> it.setHeader(name, value));
    call.setCarrier(request);
    call.setRemoteServiceName(SERVICE);
    return Observation.createNotStarted("canvas.render", () -> call, observations)
        .observe(() -> send(request.build(), to));
  }

  private boolean send(HttpRequest request, Path to) {
    try {
      var response = http.send(request, answer -> receive(answer, to));
      var refusal = response.body().refusal();
      if (refusal == null) {
        return true;
      }
      var status = response.statusCode();
      if (status == IMPOSSIBLE) {
        LOG.warn("canvas-render cannot draw a canvas: {}", refusal);
        return false;
      }
      throw new DependencyUnavailable(SERVICE, new IOException("HTTP " + status + " " + refusal));
    } catch (IOException e) {
      throw new DependencyUnavailable(SERVICE, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailable(SERVICE, e);
    }
  }

  private static HttpResponse.BodySubscriber<Answer> receive(
      HttpResponse.ResponseInfo answer, Path to) {
    return answer.statusCode() == 200
        ? BodySubscribers.mapping(BodySubscribers.ofFile(to), file -> new Answer(null))
        : BodySubscribers.mapping(
            BodySubscribers.ofString(java.nio.charset.StandardCharsets.UTF_8), Answer::new);
  }
}
