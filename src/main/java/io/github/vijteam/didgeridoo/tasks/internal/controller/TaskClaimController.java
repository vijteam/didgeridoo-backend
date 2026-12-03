package io.github.vijteam.didgeridoo.tasks.internal.controller;

import io.github.vijteam.didgeridoo.spaces.api.SpaceActorResolver;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskAssignmentService;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskView;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.security.Principal;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/spaces/{spaceId}/tasks/{taskId}")
public class TaskClaimController {
    private final SpaceActorResolver actors;
    private final TaskAssignmentService assignments;
    private final TaskRequestParser parser;

    public TaskClaimController(
            SpaceActorResolver actors,
            TaskAssignmentService assignments,
            TaskRequestParser parser) {
        this.actors = actors;
        this.assignments = assignments;
        this.parser = parser;
    }

    @PostMapping(value = "/claim", consumes = MediaType.APPLICATION_JSON_VALUE)
    public TaskView claim(
            Principal principal,
            @PathVariable UUID spaceId,
            @PathVariable UUID taskId,
            @RequestBody String body,
            @RequestParam MultiValueMap<String, String> query) {
        UUID actor = actor(principal, query);
        parser.claim(body);
        return assignments.claim(spaceId, actor, taskId);
    }

    @DeleteMapping("/claim")
    public TaskView release(
            Principal principal,
            @PathVariable UUID spaceId,
            @PathVariable UUID taskId,
            @RequestParam MultiValueMap<String, String> query) {
        return assignments.release(spaceId, actor(principal, query), taskId);
    }

    @PostMapping(value = "/claims", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TaskView> createClaim(
            Principal principal,
            @PathVariable UUID spaceId,
            @PathVariable UUID taskId,
            @RequestBody(required = false) String body,
            @RequestParam MultiValueMap<String, String> query) {
        UUID actor = actor(principal, query);
        if (body != null) {
            parser.claim(body);
        }
        var result = assignments.claim(spaceId, actor, taskId);
        var location = URI.create("/api/v1/spaces/" + spaceId + "/tasks/" + taskId + "/assignment");
        return ResponseEntity.created(location).body(result);
    }

    private UUID actor(Principal principal, MultiValueMap<String, String> query) {
        UUID actor = actors.requireUser(principal);
        TaskQueryParameters.validate(query, Set.of());
        return actor;
    }
}
