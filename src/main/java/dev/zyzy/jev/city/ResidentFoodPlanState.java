package dev.zyzy.jev.city;

import dev.zyzy.jev.ai.Action;
import net.minecraft.nbt.*;
import java.util.*;

/** Ordinary saved preferences and personal outcomes, never an action permission or food account. */
public final class ResidentFoodPlanState {
    public record Result(long tick,String action,String result) {
        public Result {if(tick<0||action==null||action.length()>32||result==null||result.length()>200)throw new IllegalArgumentException("food-plan-result");}
    }
    public record View(String goal,long revision,List<Result> recentResults) {
        public View {recentResults=List.copyOf(recentResults);if(goal==null||!goal.equals("UNPLANNED")&&!goals().stream().anyMatch(a->a.name().equals(goal))||revision<0||goal.equals("UNPLANNED")&&revision!=0||recentResults.size()>4)throw new IllegalArgumentException("food-plan-view");}
    }
    public static Set<Action> goals(){return Set.of(Action.FEED_SELF,Action.BUILD_RESERVE,Action.CONTRIBUTE,Action.REST);}
    private UUID city;
    private String goal="UNPLANNED",facts="";
    private long revision,nextReviewTick,resultRevision,seenMeals=-1;
    private final ArrayDeque<Result> results=new ArrayDeque<>();
    private final LinkedHashSet<String> declined=new LinkedHashSet<>();
    private String requestFacts="";
    private long nextRequestTick;
    private String contactFacts="";private long nextContactTick;
    private String privateSeedFacts="";private long nextPrivateSeedTick;
    private String noticeFacts="";private long nextNoticeTick;
    public boolean needsPublicNotice(String current,long now){return !goal.equals("UNPLANNED")&&now>=nextNoticeTick&&!noticeFacts.equals(current);}
    public void readPublicNotice(String current,long now){if(current.length()>4096||now<0)throw new IllegalArgumentException("public-notice-facts");noticeFacts=current;nextNoticeTick=now+200;}
    public void deferPublicNotice(long now){if(now<0)throw new IllegalArgumentException("public-notice-tick");nextNoticeTick=now+200;}
    public View view(){return new View(goal,revision,List.copyOf(results));}
    public boolean hasState(){return city!=null;}
    public UUID city(){return city;}
    public boolean bind(UUID expected){if(city==null)city=expected;return city.equals(expected);}
    public long resultRevision(){return resultRevision;}
    public boolean needsReview(String current,long now){return now>=nextReviewTick&&(goal.equals("UNPLANNED")||!facts.equals(current));}
    public void selected(Action choice,String originalFacts,long now){if(!goals().contains(choice))throw new IllegalArgumentException("food-plan-goal");goal=choice.name();revision++;facts=originalFacts;nextReviewTick=now+200;}
    public void defer(long now){nextReviewTick=now+200;}
    public boolean needsPublicRequest(String current,long now){return !goal.equals("UNPLANNED")&&now>=nextRequestTick&&!requestFacts.equals(current);}
    public void requested(String current,long now){if(current.length()>4096||now<0)throw new IllegalArgumentException("food-request-facts");requestFacts=current;nextRequestTick=now+200;}
    public void deferPublicRequest(long now){nextRequestTick=now+200;}
    public boolean needsPublicContact(String current,long now){return !goal.equals("UNPLANNED")&&now>=nextContactTick&&!contactFacts.equals(current);}
    public void contacted(String current,long now){if(current.length()>4096||now<0)throw new IllegalArgumentException("public-contact-facts");contactFacts=current;nextContactTick=now+200;}
    public void deferPublicContact(long now){nextContactTick=now+200;}
    public boolean needsPrivateSeedChoice(String current,long now){return now>=nextPrivateSeedTick&&!privateSeedFacts.equals(current);}
    public void privateSeedChosen(String current,long now){if(current.length()>4096||now<0)throw new IllegalArgumentException("private-seed-facts");privateSeedFacts=current;nextPrivateSeedTick=now+200;}
    public void deferPrivateSeedChoice(long now){nextPrivateSeedTick=now+200;}
    public void result(long tick,String action,String result,boolean substantive){results.addLast(new Result(tick,action,result.length()>200?result.substring(0,200):result));while(results.size()>4)results.removeFirst();if(substantive)resultRevision++;}
    public void observeMeals(long meals,long tick){if(seenMeals>=0&&meals>seenMeals)result(tick,"EAT","consumed-meals:"+(meals-seenMeals),true);seenMeals=meals;}
    public boolean declined(String key){return declined.contains(key);}
    public void decline(String key){declined.add(key);while(declined.size()>8)declined.remove(declined.iterator().next());}
    public NbtCompound toNbt(){var n=new NbtCompound();n.putInt("schema",1);n.putString("noticeFacts",noticeFacts);n.putLong("nextNotice",nextNoticeTick);n.putString("privateSeedFacts",privateSeedFacts);n.putLong("nextPrivateSeed",nextPrivateSeedTick);n.putString("contactFacts",contactFacts);n.putLong("nextContact",nextContactTick);n.putString("requestFacts",requestFacts);n.putLong("nextRequest",nextRequestTick);n.putUuid("city",city);n.putString("goal",goal);n.putLong("revision",revision);n.putString("facts",facts);n.putLong("next",nextReviewTick);n.putLong("resultRevision",resultRevision);n.putLong("seenMeals",seenMeals);var rows=new NbtList();for(var r:results){var v=new NbtCompound();v.putLong("tick",r.tick());v.putString("action",r.action());v.putString("result",r.result());rows.add(v);}n.put("results",rows);var refusals=new NbtList();for(var key:declined)refusals.add(NbtString.of(key));n.put("declined",refusals);return n;}
    public static ResidentFoodPlanState fromNbt(NbtElement value){var s=new ResidentFoodPlanState();if(value==null)return s;try{if(!(value instanceof NbtCompound n)||n.getInt("schema")!=1) return s;s.noticeFacts=n.getString("noticeFacts");s.nextNoticeTick=n.getLong("nextNotice");if(s.noticeFacts.length()>4096||s.nextNoticeTick<0)throw new IllegalArgumentException();s.privateSeedFacts=n.getString("privateSeedFacts");s.nextPrivateSeedTick=n.getLong("nextPrivateSeed");if(s.privateSeedFacts.length()>4096||s.nextPrivateSeedTick<0)throw new IllegalArgumentException();s.contactFacts=n.getString("contactFacts");s.nextContactTick=n.getLong("nextContact");if(s.contactFacts.length()>4096||s.nextContactTick<0)throw new IllegalArgumentException();s.requestFacts=n.getString("requestFacts");s.nextRequestTick=n.getLong("nextRequest");if(s.requestFacts.length()>4096||s.nextRequestTick<0)throw new IllegalArgumentException();s.city=n.getUuid("city");s.goal=n.getString("goal");s.revision=n.getLong("revision");s.facts=n.getString("facts");s.nextReviewTick=n.getLong("next");s.resultRevision=n.getLong("resultRevision");s.seenMeals=n.getLong("seenMeals");if(s.facts.length()>4096||s.nextReviewTick<0||s.resultRevision<0||s.seenMeals< -1)throw new IllegalArgumentException();var rows=n.getList("results",NbtElement.COMPOUND_TYPE);if(rows.size()>4)throw new IllegalArgumentException();for(var v:rows){var r=(NbtCompound)v;s.results.add(new Result(r.getLong("tick"),r.getString("action"),r.getString("result")));}var refused=n.getList("declined",NbtElement.STRING_TYPE);if(refused.size()>8)throw new IllegalArgumentException();for(var v:refused){String key=v.asString();if(key.length()>4096)throw new IllegalArgumentException();s.declined.add(key);}s.view();return s;}catch(RuntimeException invalid){return new ResidentFoodPlanState();}}
}
