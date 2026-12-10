package vn.tsolve.knowledgegap.service;

import java.util.Set;
import java.util.UUID;

public interface KnowledgeGapTopics {
    /** Open topics of these Departments (Department public ids); an empty set = the whole Workspace. */
    long openCount(Set<UUID> departmentIds);
}
