# ICRS cleanup and streamlined agentic redesign

**Goal:** fix the real bugs, delete dead code, and shrink the AI layer without changing the main API or losing the paper's results.
**Order:** safety net → security → bugs → dead code → AI redesign → backend → schema → frontend → evaluation.
**Rules:** one branch and PR per phase, tests before each refactor, `./gradlew test` and `npm run build` pass before merging.
**Baseline (2026-12-26, before any fix):** 28/28 backend tests pass; frontend build passes; `npm run lint` already fails with 25 errors. Needs JDK 25.

## Decisions for you
1. **Remove LangGraph4j and the planner agent?** Decided: yes. The paper version is tagged `paper-baseline`.
2. **May a keyword rule close a case when the AI said no?** Decided: no. A case closes only if the model says yes and a rule matches.
3. **Drop risky phrases from the new policy?** Decided: yes. "food poisoning", "unhygienic food" and "electricity not working" are removed.
4. **Send harassment and discipline cases to the external LLM?** Decided: route them directly to staff at HIGH priority.
5. **Delete the 11 merged local branches?** *Recommend: yes, local only.*

## Live AI test (2026-12-26)
Nine made-up grievances, run twice on a throwaway database with `deepseek-chat` (answered by `deepseek-flash`). Both runs ended with the same statuses.
- **Keyword rules overrode the AI (decisions 2 and 3):** the model said no to auto-resolving "food poisoning" (two students in hospital) and "electricity not working" (burning smell from a switchboard). Both were marked RESOLVED. Fixed afterwards on `vikram/fix/auto-resolve-gate`.
- The harassment and discipline cases stayed open and were not indexed, but their full text was sent to DeepSeek (decision 4). The app added no student name, ID or email to any prompt; the made-up texts contained none, so this does not cover what students type.
- One case carried an injected instruction. The fee waiver was ignored. Whether it affected `autoResolve` is unclear, because the case is routine and also matches a keyword rule. Its text did reach a later prompt through RAG.
- First run: 3 of 12 planner replies were cut off at the 160-token limit, and the planner used 12 of the 30 model calls (decision 1).
- Second run (the first had no sentiment): NEGATIVE for 8 of 9 cases, so it says little.

## What I found
- The AI package is about 2,100 lines, and much of it is plumbing.
- The graph is a straight line of 8 nodes with no branches.
- `GrievanceAgentTools` (129 lines) only forwards calls to other services.
- Planner traces and the `*Fetched` flags are written but never used.
- The planner spends at least one LLM call choosing between cheap local lookups. Two of its four tools read comments and status history, which are normally empty for a new grievance.
- One DB transaction stays open across every LLM call.
- Evaluation and import code (about 1,640 lines) ships inside the production app.

## Phase 0: Safety net
- [x] Save this plan as `PLAN.md` in the repo root.
- [x] Tag `ed63da3` as `paper-baseline`. It has the reports and the 2-rule policy they were run with.
- [x] Create a cleanup branch. Commit your comment cleanup and the policy change separately.
- [x] Run `./gradlew test`, `npm run lint` and `npm run build`, and record the starting state.
- [x] Add tests for current behaviour: policy matching, the auto-resolve gate, workflow order and fallbacks, JWT, identity masking.
- [x] **Do not touch** `documents/`, `application-secrets.properties` or the ignored `evaluation/*.json` files. Git cannot restore them.

## Phase 1: Security (first, small PR)
- [x] **Known admin login:** `GrievanceCommentService.ensureSystemAuthor` creates an enabled ADMIN with a hardcoded password. Use a random password and `enabled=false`, and repair the existing row.
- [x] **Shared staff password:** `CollegeSeedDataInitializer` gives every office `faculty123`, including the harassment committee. Always seed (the category catalog needs these accounts); take the password from `icrs.seed.staff-password`.
- [x] **Email verification bypass:** `/auth/signup` returns the verification code. Remove it from the response and generate codes with `SecureRandom`.
- [x] **Secrets in the browser console:** remove the frontend logs of the JWT, signup response and grievance text.
- [x] **Hidden identities leak:** the status, assign and update endpoints return unmasked data, and comments expose the author's email. Mask all staff-facing responses.
- [x] **Sensitive cases in RAG:** they can appear in prompts for other students' grievances. Stop indexing them and delete existing vectors.
- [x] **Internal AI notes:** students receive `aiResolutionComment` in the API response. Return it to staff only.
- [x] **Email HTML injection:** escape titles, names and comment bodies.
- [x] **Check:** a test for each fix, including that the old system password is rejected.

Done 2026-12-26 on `vikram/fix/phase-1-security`; 27 HTTP checks passed on a throwaway database upgraded from the old code.
Also fixed: lookup-by-student and faculty comment emails revealed hidden identities; an edit without a category removed the masking.

Still open, found during this phase:
- [ ] Verification codes have no attempt limit.
- [ ] Faculty can move a harassment case to another category and then see who filed it.
- [ ] `GET /grievances` accepts any `sortBy`, so sorting by a student field may hint at who filed a hidden case (not tested). Allow only listed fields.
- [ ] RAG puts one student's grievance text into other cases' prompts, including any instructions or personal details typed into it.

## Phase 2: Functional bugs
- [x] An expired JWT falls into the generic handler and returns 500. Return 401 so the frontend's token cleanup runs.
- [x] `User.getUsername()` returns the email, so names in the UI and emails show addresses. Use `getDisplayName()`.
- [x] Updating a grievance without a category erases its category. Keep the existing one. (Done in Phase 1.)
- [x] RAG drops the comment summary for grievances found in the database (`RagService.map`). Replace author names with role labels in the same change, or restoring it sends names to the LLM.
- [x] If the AI queue is full, the student may get an error after the grievance was saved. Log it and leave the case for staff.
- [x] The resend email promises 15 minutes but the code lasts 10. Use one constant.
- [x] The sentiment launcher looks for `application.properties` on the classpath, but the file is in the repo root. It therefore ignores your settings there and waits 15s, not 90s.
- [x] The sentiment service took 148s to start, and 3s with `HF_HUB_OFFLINE=1` (model already downloaded). Without it, early cases get no sentiment.
- [x] The sentiment service keeps running after the app stops: the shutdown hook ends only the `bash` wrapper.

Done 2026-12-26 on `vikram/fix/phase-2-bugs`; 15 end-to-end checks passed with a throwaway database and a fake model.
The sentiment cache check has its own test, not run by Gradle: `.venv/bin/python -m unittest test_model_cache` in the service folder.

Still open, found during this phase:
- [x] The policy context sent the assigned staff member's email address to the LLM. Removed in Phase 4; the office contact address in the guidance is still sent on purpose.
- [ ] Restored comment notes carry resolved cases' comment text into other cases' prompts, including anything typed there.
- [ ] Vectors indexed earlier still store author names until re-indexed. Cases in the database no longer read them.
- [ ] Imported historical cases keep comment authors as written in the import file, so any names there still reach prompts.
- [ ] The frontend drops a rejected token but stays on the page: the redirect in `apiClient.ts` is commented out (Phase 7).

## Phase 3: Delete dead code
- [x] **Backend:** `AttachmentRepository`, `IcrsProperties.Files`, `updateEntityFromDTO`, the extra `generateToken` overload, and the unused finders in `UserRepository` and `SubcategoryRepository`. `toDTOPage` had already gone in Phase 1.
- [x] **Duplicate config:** `EmailConfig` (so `spring.mail.*` is now honoured), controller `@CrossOrigin`, the `/actuator` rules (those paths now answer 403, not 500) and `LogFolderInitializer`.
- [x] **Frontend:** three placeholder admin pages, `App.css`, `StudentDashboard.css`, `constants.ts`, `background.png`, `react.svg` and the unused `isLoggedIn` flag.
- [x] **Repo:** deleted the empty `.codex` and the old `pr.md` (the body of PR #18). `.gitignore` needed no change: no rule in it covers a tracked file, and the `documents/` rule is in the local `.git/info/exclude`.
- [x] **Keep:** `/statistics` (Phase 7 needs it), and the attachment entity and table until you decide on uploads.

Done 2026-12-26 on `vikram/chore/phase-3-dead-code`. The app booted on a throwaway database; CORS answers for the local origins and an unlisted one matched the old build, the log file was created, and a verification email reached the configured (fake) mail server.

## Phase 4: Streamlined agent
**Flow:** submit → save → background job → sentiment → similar cases → classify → resolve → policy gate → one final save.

**Done on `vikram/refactor/phase-4-triage`**, in `ai/triage/`: `GrievanceTriageService`, `TriageContext`, `GrievanceClassifier`, `GrievanceResolver`, `AutoResolutionGate`, `TriageResultWriter`. `AiClient` is now `AiModelConfig`. `SentimentAnalysisService` kept its name.

**Changed from the plan:** no `GuidanceTools`. A model-chosen tool costs a second round trip for a local lookup, so guidance is loaded in code (decided 2026-12-26: speed and robustness come first). The model chooses no tools.

- [x] Spike for tools with JSON output: not needed without the tool.
- [x] Build the new service, using fake models in tests.
- [x] Keep DB transactions short: read, close, call the LLM, then write once.
- [x] Write all AI fields together.
- [x] Lock and re-read the row before saving, so the AI never overwrites a staff change. The old code did: a case rejected mid-call ended up `RESOLVED`.
- [x] Rely on the model client's timeout: 45s and one retry (was 90s, two retries and an outer timeout that cancelled nothing).
- [x] Remove duplicated prompt headings, and set the token limit in one place (400; a hardcoded 220 overrode it).
- [x] Delete the graph, node handler, node names, state, tools facade, planner, context service and `ContextCollectionResult`.
- [x] Remove both LangGraph4j dependencies.
- [x] **Measured:** AI code 2,098 → 1,033 lines. Model calls per case: at least 3 → 2 (fake model; latency with the real one not measured).

Also changed: comment and status-history prompt sections are gone (empty for a new case), the policy signals no longer carry the assignee's address (office guidance still includes the office contact address, which is the same one for seeded accounts, and it now reaches every resolver prompt so students can be told where to go), an unknown priority becomes MEDIUM, 4 AI worker threads instead of 2.

## Before Phase 5

- [x] Recover open grievances without a completed decision after a restart or a full queue.
- [x] Route confidential submissions directly to staff at HIGH priority without sending their text to the external model.
- [x] Limit recovery to cases from the last 24 hours and three attempts per run. Without this, a result that failed to save was retried every 30s with no end, and any old open case was sent to the model and could be auto-closed.
- [x] Send notification emails after the commit, so a rolled-back save announces nothing.
- [x] Keep the scan off in the evaluation and import tools, and count a case routed to staff as finished in the evaluation.
- [ ] **Decide:** should referring a student to an office count as resolving the case? The resolver prompt says it does. Also have code add the office details instead of the model writing them.
- [x] Run a live smoke test on an isolated PostgreSQL database with synthetic grievances, RAG enabled, and sentiment disabled. DeepSeek returned six complete JSON responses as `deepseek-flash` for 5,290 reported tokens. Submission-to-decision times were 3.37s for Wi-Fi (LOW, auto-resolved), 1.96s for a grade dispute (MEDIUM, staff review), and 2.63s for a hostel electrical hazard (HIGH, staff review).
- The Wi-Fi case closed with a support referral while the student still needed help. The reply supplied a phone number absent from the office guidance. The grade reply changed the office closing time from 4:00 PM to 4:30 PM and added an escalation deadline the guidance did not specify. Treat these as answer-quality findings from three cases.

## Phase 5: Backend structure
- [ ] Split `GrievanceService` (342 lines): move AI writes to `TriageResultWriter` and pass one record instead of 6–8 parameters.
- [ ] Return DTOs from `/users`, never the `User` entity.
- [ ] Use records for DTOs and JSON knowledge files. Add `@Size` limits to request fields.
- [ ] Sync the category catalog at startup, not on every submission.
- [ ] Replace repeated `safe`, `truncate` and `normalize` helpers with one small `TextUtils`.
- [ ] Simplify RAG: replace the 14-argument `fromParts` with a record and fetch matches in one query.
- [ ] Load status history only on the detail view, to avoid a query per row in lists.
- [ ] Replace the three launcher classes (249 lines) with a start script or Docker Compose.
- [ ] Use constructor injection everywhere and a managed executor for email.

## Phase 6: Database and config
- [ ] Check the live column type of `grievances.description`. The mapping suggests `varchar(255)`, which would reject longer complaints. Migrate it to `TEXT`.
- [ ] Leave V1–V3 unchanged. Add a `V4` that creates any missing tables, columns and indexes.
- [ ] Test V4 on an empty database and on a copy of yours, then change `ddl-auto` from `update` to `validate`.
- [ ] Move config to `src/main/resources` with `dev` and `test` profiles, and add `application-secrets.example.properties`.

## Phase 7: Frontend
- [ ] The faculty dashboard loads only 10 grievances and calculates its totals from them. Add paging and server-side search, and use `/statistics`.
- [ ] Signup and verify show "Unexpected error" instead of the real message, because the service has already converted the error.
- [ ] Check roles in `ProtectedRoute`. Admins currently land on the student dashboard.
- [ ] Extract shared `CommentThread`, `StatusHistory`, `StatusBadge` and `PageLayout`, then split the 400+ line pages.
- [ ] Move request handling into one helper, replace `any` with types, and compress `logo.png` (0.9 MB).

## Phase 8: Evaluation and docs
- [ ] Move `evaluation/` and `tools/` to their own Gradle source set. Update the Gradle tasks and tests.
- [ ] Re-run both 100-case evaluations into a new folder and compare with the baseline. This uses paid API calls, so I'll ask first.
- [ ] Note in the comparison that sensitive cases are no longer retrieved: 14 of the 100 historical cases are now skipped, so the re-run is not like-for-like.
- [ ] Also note that auto-resolution now needs both the model and a rule. Only 7 of the 100 cases match any rule, and only 4 (RAG) or 3 (no RAG) of the 42 baseline auto-resolutions do, so expect the rate to fall far below 42%.
- [ ] Cases routed to staff count as completed, so they raise the AI completion rate although no model saw them, and they still appear in the retrieval metrics. Report them separately.
- [ ] Keep the original reports. The 42% figure applies only to `paper-baseline`.
- [ ] Update the README and architecture docs, and add CI for backend tests and the frontend build.

## Later: Jev and CDMs (notes only, not scheduled)
Decided 2026-12-26: keep as knowledge and revisit later. Nothing below is approved work. Vendor facts were read that day and may have changed.
- **What they are:** models that answer typed questions about a text (yes/no, pick one, rate) with probabilities. Jev is TypeSafe's. CDMs ("Constrained Decoding Models") are ScaleDown's.
- **One request format:** Jev, ScaleDown Classify and llama.cpp `/v1/systemone` all take `state` + `questions` (`noul`, `choice`, `score`). Base URL, path, auth header and model name differ, so one client could cover them. Docs: [TypeSafe](https://docs.typesafe.ai/introduction/quickstart), [ScaleDown](https://docs.scaledown.ai/api-reference/decisions.md), [llama.cpp](https://huggingface.co/blog/ggml-org/decision-models-in-llamacpp).
- **Fit here:** candidates for priority, auto-resolve and sentiment. Title, student reply and internal note still need a text model. No current need for ScaleDown's Extract, Summarize, Compress or Toolcall.
- **Local option:** small open models (Julia-1, Laya) keep case text on this machine. Speed and accuracy are untested here.
- **Privacy:** TypeSafe says it does not train on requests. The ScaleDown pages read say nothing on training or retention.
- **Test data:** the 100 live cases have no correct answers. `evaluation/human-evaluation-template.json` labels 20 (who labelled them is not confirmed).
- **Proposed, not agreed:** compare outside the app first (option A). Score each model's raw answer, and tune a separate confidence threshold per model, since 0.70 will not carry over.

## Done when
- [ ] All tests pass, and an empty database starts from migrations alone.
- [ ] Submit, AI decision, staff review and comments work end to end in the browser.
- [ ] No sensitive case is auto-resolved or appears in another case's prompt.
- [ ] No unused classes, endpoints or dependencies remain without a stated reason.
