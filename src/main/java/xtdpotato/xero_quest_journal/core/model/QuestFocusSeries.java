package xtdpotato.xero_quest_journal.core.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Resolves the same directed unlock links for the journal and the server. */
public final class QuestFocusSeries {
    private static final String TASK_PREFIX = "task:";
    private final Map<String, List<String>> members = new HashMap<>();
    private final Map<String, List<String>> successors = new HashMap<>();
    private final Map<String, Set<String>> cached = new LinkedHashMap<>(16, .75F, true);

    public QuestFocusSeries(List<QuestDefinition> quests, Function<String, String> groupOf) {
        for (QuestDefinition quest : quests) {
            members.computeIfAbsent(groupOf.apply(quest.id()), ignored -> new ArrayList<>()).add(quest.id());
            for (String parent : quest.parents()) {
                successors.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(quest.id());
            }
        }
    }

    public static String taskScope(String id) { return TASK_PREFIX + id; }

    public static String rootTask(String scope) {
        return scope.startsWith(TASK_PREFIX) ? scope.substring(TASK_PREFIX.length()) : "";
    }

    public boolean hasSuccessors(String taskId) { return successors.containsKey(taskId); }

    public List<String> successors(String taskId) {
        return List.copyOf(successors.getOrDefault(taskId, List.of()));
    }

    public Set<String> tasks(String scope) {
        if (scope.isBlank()) return Set.of();
        Set<String> existing = cached.get(scope);
        if (existing != null) return existing;
        String root = rootTask(scope);
        var visited = new LinkedHashSet<>(root.isEmpty() ? members.getOrDefault(scope, List.of()) : List.of(root));
        var queue = new ArrayDeque<>(visited);
        while (!queue.isEmpty()) {
            for (String child : successors.getOrDefault(queue.removeFirst(), List.of())) {
                if (visited.add(child)) queue.addLast(child);
            }
        }
        Set<String> result = java.util.Collections.unmodifiableSet(visited);
        cached.put(scope, result);
        if (cached.size() > 32) cached.remove(cached.keySet().iterator().next());
        return result;
    }
}
