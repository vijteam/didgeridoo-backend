package io.github.vijteam.didgeridoo.tasks.internal.service;

import io.github.vijteam.didgeridoo.tasks.internal.model.Task;
import io.github.vijteam.didgeridoo.tasks.internal.repository.TaskTagRepository;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class TaskSnapshots {
    private final TaskTagRepository tags;

    TaskSnapshots(TaskTagRepository tags) {
        this.tags = tags;
    }

    TaskView view(Task task) {
        return TaskView.from(task, tags.forTask(task.getSpaceId(), task.getId()));
    }

    Page<TaskView> views(Page<Task> tasks) {
        var byTask = tags.forTasks(tasks.getContent().stream().map(Task::getId).toList());
        return tasks.map(task -> TaskView.from(task, byTask.getOrDefault(task.getId(), List.of())));
    }
}
