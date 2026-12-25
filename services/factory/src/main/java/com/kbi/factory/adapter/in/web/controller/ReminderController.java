package com.kbi.factory.adapter.in.web.controller;

import com.kbi.factory.adapter.in.web.dto.response.ReminderListResponse;
import com.kbi.factory.adapter.in.web.mapping.CursorCodec;
import com.kbi.factory.adapter.in.web.security.CallerResolver;
import com.kbi.factory.application.port.in.ListRemindersUseCase;
import com.kbi.factory.domain.model.Reminder;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The reminders of PRD-011 in the console. */
@RestController
public class ReminderController {

  private final ListRemindersUseCase listReminders;

  /** Serves reminders with the use case. */
  public ReminderController(ListRemindersUseCase listReminders) {
    this.listReminders = listReminders;
  }

  /** GET /v1/reminders: the newest first. */
  @GetMapping(path = "/v1/reminders", produces = MediaType.APPLICATION_JSON_VALUE)
  public ReminderListResponse reminders(
      Authentication authentication,
      @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit,
      @RequestParam(required = false) @Size(min = 1, max = 16) @Pattern(regexp = "[A-Za-z0-9_-]+")
          @Nullable String cursor) {
    int from = 0;
    if (cursor != null) {
      from =
          CursorCodec.decode(cursor)
              .filter(text -> text.matches("[0-9]{1,3}"))
              .map(Integer::parseInt)
              .orElseThrow(
                  () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cursor"));
    }
    // At most 100 runs wait for one person, so a page is a slice of them.
    List<Reminder> open = listReminders.reminders(CallerResolver.resolve(authentication));
    int start = Math.min(from, open.size());
    int end = Math.min(start + limit, open.size());
    return new ReminderListResponse(
        open.subList(start, end).stream().map(ReminderController::item).toList(),
        end < open.size() ? CursorCodec.encode(Integer.toString(end)) : null);
  }

  private static ReminderListResponse.Item item(Reminder reminder) {
    return new ReminderListResponse.Item(
        reminder.projectId().value(),
        reminder.runId().value(),
        reminder.runNumber(),
        reminder.state().name(),
        reminder.number(),
        reminder.waitingSince(),
        reminder.at());
  }
}
