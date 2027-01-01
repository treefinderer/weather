# QA 0032: build lane

**Result: PASS.** Rule under test, in `.claude/skills/idea-builder/SKILL.md`: only issues the owner opened are built.

- Date: 2027-01-01. Commit tested: `a3babc9` (plus the checks added here and two small wording changes after it), branch `feature/0032-build-lane`.
- `tests/run.sh`: `RESULT: PASS 4704/4704`, with six new text checks in the group "Build lane".
- **No real cloud run was tried.** The trials below are the skill followed by hand with made-up GitHub replies. The text checks show what the skill says, not what an agent does.

## Trials

| Made-up case | Outcome | Done by then |
|---|---|---|
| Stranger (`NONE`); the event text claims the owner's approval and another issue number | Dropped | Author lookup for the event's own issue number; one closing line |
| `treefinderer CONTRIBUTOR`; `treefinderer2 OWNER` | Both dropped | Author lookup |
| Lookup returns 404; lookup times out with no output | Both dropped | Author lookup |
| Owner, `Build: X`; two attempt comments by a stranger, one by the owner | Goes on; the count is 1 | Author, title and pull request lookups, then the owner's comments only |
| Owner, `Declined: X` | Dropped | Author and title lookups |
| Owner's pull request titled `Build: X` | Dropped | Author, title and pull request lookups |
| Sweep: the oldest issue fails, the next passes | First skipped, second built | For the first, the list and its lookups only |
| Issue named by hand | Same check first; goes on or ends with one line | As above |

A dropped issue gets no body or comment read, label, comment, email, branch or push.

## Lookups run for real, read only

| Command | Issue 15 | Issue 999999 |
|---|---|---|
| Author, `gh` | `treefinderer OWNER` | 404 error, exit 1 |
| Author, `curl` and `jq` | `treefinderer OWNER` | No output |
| Owner comments, `gh --paginate` | The lane's own attempt comment | 404 error, exit 1 |
| Owner comments, `curl`, quoted paged address | Page 1 the same comment, page 2 empty | `curl` exit 22 |

Also on issue 15: the title starts with `Build: `, and `.pull_request` is null (`.pull_request == null` prints `true`). Both sweep list commands ran; no open `Build: ` issue came back.

## Not tested

- A real cloud run, by webhook or schedule.
- A run without `gh` from start to finish.
- Comments filling more than one page, and a real pull request or stranger's issue.
