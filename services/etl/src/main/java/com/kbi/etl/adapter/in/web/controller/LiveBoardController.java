package com.kbi.etl.adapter.in.web.controller;

import com.kbi.etl.adapter.in.web.dto.response.BoardSettingsResponse;
import com.kbi.etl.adapter.in.web.dto.response.LiveBoardResponse;
import com.kbi.etl.adapter.in.web.security.CallerResolver;
import com.kbi.etl.application.model.result.LiveView;
import com.kbi.etl.application.port.in.ReadLiveBoardUseCase;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * The live boards, present only with {@code dashboards-and-sharing}; their page is a static file.
 */
@RestController
public class LiveBoardController {

  private final ReadLiveBoardUseCase boards;
  private final BoardSettingsResponse settings;

  /** Serves the boards; people sign in with the client at the issuer. */
  public LiveBoardController(ReadLiveBoardUseCase boards, String issuer, String clientId) {
    this.boards = boards;
    this.settings = new BoardSettingsResponse(issuer, clientId, boards.boards());
  }

  /** GET /v1/live-boards/{dataset}. */
  @GetMapping(path = "/v1/live-boards/{dataset}", produces = MediaType.APPLICATION_JSON_VALUE)
  public LiveBoardResponse read(Authentication authentication, @PathVariable String dataset) {
    LiveView board = boards.read(CallerResolver.resolve(authentication), dataset);
    Instant latest = board.latestEventAt();
    return new LiveBoardResponse(
        board.dataset().value(),
        board.measuredAt(),
        latest,
        latest == null
            ? null
            : Math.max(Duration.between(latest, board.measuredAt()).toSeconds(), 0),
        board.minutes().stream()
            .map(minute -> new LiveBoardResponse.Minute(minute.start(), minute.events()))
            .toList());
  }

  /** GET /boards/settings; nothing in it is secret. */
  @GetMapping(path = "/boards/settings", produces = MediaType.APPLICATION_JSON_VALUE)
  public BoardSettingsResponse settings() {
    return settings;
  }
}
