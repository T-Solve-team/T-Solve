package vn.tsolve.project.dto;

/** Who changes the members of the Workspace's Projects (decision P16): Jira WHILE a Jira project role is mapped. */
public enum MembersSource {
    JIRA,
    T_SOLVE;

    public static MembersSource of(boolean fromJira) {
        return fromJira ? JIRA : T_SOLVE;
    }
}
