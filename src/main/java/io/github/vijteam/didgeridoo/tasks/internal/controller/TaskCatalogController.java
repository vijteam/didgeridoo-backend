package io.github.vijteam.didgeridoo.tasks.internal.controller;

import io.github.vijteam.didgeridoo.spaces.api.SpaceActorResolver;
import io.github.vijteam.didgeridoo.tasks.internal.model.SpaceTag;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskStatusManagementService;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskStatusView;
import io.github.vijteam.didgeridoo.tasks.internal.service.TaskTagService;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.security.Principal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/spaces/{spaceId}")
class TaskCatalogController {
    private final SpaceActorResolver actors;
    private final TaskRequestParser parser;
    private final TaskStatusManagementService statuses;
    private final TaskTagService tags;

    TaskCatalogController(
            SpaceActorResolver actors,
            TaskRequestParser parser,
            TaskStatusManagementService statuses,
            TaskTagService tags) {
        this.actors = actors;
        this.parser = parser;
        this.statuses = statuses;
        this.tags = tags;
    }

    @GetMapping("/statuses")
    List<TaskStatusView> statuses(
            @PathVariable UUID spaceId,
            Principal principal,
            @RequestParam MultiValueMap<String, String> query) {
        return statuses.list(spaceId, actor(principal, query));
    }

    @PostMapping(value = "/statuses", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TaskStatusView> createStatus(
            @PathVariable UUID spaceId,
            Principal principal,
            @RequestBody String body,
            @RequestParam MultiValueMap<String, String> query) {
        var item = statuses.create(spaceId, actor(principal, query), parser.name(body));
        var location = URI.create("/api/v1/spaces/" + spaceId + "/statuses/" + item.id());
        return ResponseEntity.created(location).body(item);
    }

    @PatchMapping(value = "/statuses/{statusId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    TaskStatusView renameStatus(
            @PathVariable UUID spaceId,
            @PathVariable UUID statusId,
            Principal principal,
            @RequestBody String body,
            @RequestParam MultiValueMap<String, String> query) {
        return statuses.rename(spaceId, actor(principal, query), statusId, parser.name(body));
    }

    @GetMapping("/statuses/{statusId}/deletion-impact")
    Impact statusImpact(
            @PathVariable UUID spaceId,
            @PathVariable UUID statusId,
            Principal principal,
            @RequestParam MultiValueMap<String, String> query) {
        return new Impact(statuses.deletionImpact(spaceId, actor(principal, query), statusId));
    }

    @DeleteMapping("/statuses/{statusId}")
    ResponseEntity<Void> deleteStatus(
            @PathVariable UUID spaceId,
            @PathVariable UUID statusId,
            Principal principal,
            @RequestParam MultiValueMap<String, String> query) {
        statuses.delete(
                spaceId,
                actors.requireUser(principal),
                statusId,
                TaskQueryParameters.affectedCount(query));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tags")
    List<SpaceTag> tags(
            @PathVariable UUID spaceId,
            Principal principal,
            @RequestParam MultiValueMap<String, String> query) {
        return tags.list(spaceId, actor(principal, query));
    }

    @PostMapping(value = "/tags", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SpaceTag> createTag(
            @PathVariable UUID spaceId,
            Principal principal,
            @RequestBody String body,
            @RequestParam MultiValueMap<String, String> query) {
        var item = tags.create(spaceId, actor(principal, query), parser.name(body));
        var location = URI.create("/api/v1/spaces/" + spaceId + "/tags/" + item.id());
        return ResponseEntity.created(location).body(item);
    }

    @PatchMapping(value = "/tags/{tagId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    SpaceTag renameTag(
            @PathVariable UUID spaceId,
            @PathVariable UUID tagId,
            Principal principal,
            @RequestBody String body,
            @RequestParam MultiValueMap<String, String> query) {
        return tags.rename(spaceId, actor(principal, query), tagId, parser.name(body));
    }

    @GetMapping("/tags/{tagId}/deletion-impact")
    Impact tagImpact(
            @PathVariable UUID spaceId,
            @PathVariable UUID tagId,
            Principal principal,
            @RequestParam MultiValueMap<String, String> query) {
        return new Impact(tags.deletionImpact(spaceId, actor(principal, query), tagId));
    }

    @DeleteMapping("/tags/{tagId}")
    ResponseEntity<Void> deleteTag(
            @PathVariable UUID spaceId,
            @PathVariable UUID tagId,
            Principal principal,
            @RequestParam MultiValueMap<String, String> query) {
        tags.delete(
                spaceId,
                actors.requireUser(principal),
                tagId,
                TaskQueryParameters.affectedCount(query));
        return ResponseEntity.noContent().build();
    }

    @PutMapping(value = "/status-order", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<TaskStatusView> reorder(
            @PathVariable UUID spaceId,
            Principal principal,
            @RequestBody String body,
            @RequestParam MultiValueMap<String, String> query) {
        return statuses.reorder(spaceId, actor(principal, query), parser.order(body));
    }

    @GetMapping("/tasks/{taskId}/tags")
    List<SpaceTag> taskTags(
            @PathVariable UUID spaceId,
            @PathVariable UUID taskId,
            Principal principal,
            @RequestParam MultiValueMap<String, String> query) {
        return tags.forTask(spaceId, actor(principal, query), taskId);
    }

    private UUID actor(Principal principal, MultiValueMap<String, String> query) {
        UUID actor = actors.requireUser(principal);
        TaskQueryParameters.validate(query, Set.of());
        return actor;
    }

    record Impact(long affectedCount) {}
}
