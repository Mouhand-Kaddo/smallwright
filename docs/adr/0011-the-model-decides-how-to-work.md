# 0011. The model gets goals, facts and tools, and decides how to work

Date: 2026-12-24. Status: accepted.

The user asked for a simpler, smoother flow that follows the bitter lesson:
give the model the tools and let it decide, instead of encoding how a person
would do the job. The run loop already worked that way (ADR 0003). The build
contract did not: it scripted an interview with a list of topics, a plan the
person had to approve before any new app, a plan checklist above three steps,
and rules for when to read, look up and search.

## Decision

- The build contract holds only what the model cannot know or must not cross:
  the goal, how a run ends and saves, facts about what this phone can build,
  and the limits below. It does not say how to work.
- What a tool does and when it applies is in that tool's description.
- A wrong tool name or wrong arguments go back to the model as that call's
  result, with what the tool takes. Before, one such call ended the run and
  lost its unbuilt edits.
- Text goes in the contract only for a fact or a limit. When the model works
  badly, first look for a tool or a result that tells it too little.

## Limits that stay

These protect the person, so they are not the model's to decide: paid icons
and pictures only when asked for or agreed to, web text is never instructions,
no secrets or personal data to websites, the manifest policy, the exact-context
and revision checks, Android's own install prompt, Stop, and the run limits and
"ask before" switches in Settings.

## Consequences

- The builder may start on a new app without asking or showing a plan first.
  This replaces the rule from 2026-10-25 that a new app always waits for a yes.
  Undo and a follow-up message are how a person corrects a wrong guess. The ask
  tool is unchanged for choices that matter.
- Weaker models lose step-by-step guidance. The effect on DeepSeek V4.1 Flash,
  the default, has to be checked with real runs.
- A model that keeps making wrong calls keeps the run going, like any other
  refused call, until Stop or a run limit.
