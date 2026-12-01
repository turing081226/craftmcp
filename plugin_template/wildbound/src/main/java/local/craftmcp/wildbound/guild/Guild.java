package local.craftmcp.wildbound.guild;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Guild data (serialised to JSON). */
public class Guild {
    public enum Rank { LEADER, OFFICER, MEMBER, RECRUIT }

    public static class Member {
        public String name;
        public Rank rank = Rank.RECRUIT;
        public double contribution;
        public long joined;

        public Member() {}

        public Member(String name, Rank rank) {
            this.name = name;
            this.rank = rank;
            this.joined = System.currentTimeMillis();
        }
    }

    public String id;
    public String name;
    public String tag;
    public String type;
    public UUID leader;
    public Map<String, Member> members = new LinkedHashMap<>();
    public int level = 1;
    public double xp;
    public long bank;
    public List<String> storage = new ArrayList<>();
    public int projectIndex;
    public int projectProgress;
    public int projectsCompleted;
    public long created;
    public Map<String, Long> stats = new LinkedHashMap<>();
    public String motd = "";

    public Member member(UUID id) { return members.get(id.toString()); }

    public boolean can(UUID id, Rank needed) {
        Member m = member(id);
        return m != null && m.rank.ordinal() <= needed.ordinal();
    }

    public void normalize() {
        if (members == null) members = new LinkedHashMap<>();
        if (storage == null) storage = new ArrayList<>();
        if (stats == null) stats = new LinkedHashMap<>();
        if (motd == null) motd = "";
    }
}
