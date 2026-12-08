
# CommitWise

Project rules for AI coding agents. Follow these rules on every task in this repository.

---

# 1. Mandatory Java Backend Coding Restrictions

These restrictions are MANDATORY for all Java backend development in this project.

## 1.1 No Java Collections Framework

- DO NOT use ArrayList, LinkedList, HashMap, HashSet, Vector, or any other class from the Java Collections Framework to store objects.
- Do not use the Collections Framework as a workaround for storing or managing project data.
- Plain Java arrays must be used instead.
- Other `java.util` utility classes, such as Scanner, may be used when appropriate. The restriction specifically targets the Java Collections Framework.

## 1.2 Plain Arrays Only

- Use plain Java arrays such as User[], Account[], Transaction[], Commitment[] and Salary[].
- Every array must have a separate integer counter to track the number of stored elements.
- Implement adding, searching, updating, and removing records using arrays and counters.
- Do not use collections internally or indirectly to bypass this requirement.

## 1.3 Inheritance and Polymorphism

- The project must demonstrate meaningful inheritance and polymorphism.
- Use appropriate parent classes and subclasses.
- Subclasses must override parent methods where appropriate.
- Do not introduce artificial inheritance just to satisfy the requirement.
- Preserve existing inheritance relationships when modifying related modules.

## 1.4 Custom Exceptions

- Create appropriate custom exception classes for invalid situations.
- Throw and catch these exceptions correctly.
- Do not replace all error handling with generic exceptions.
- Reuse existing custom exceptions when appropriate instead of creating unnecessary duplicates.

## 1.5 Text-File Persistence

- All persistent project data must be saved to text files.
- Data must be correctly reloaded when the application restarts.
- Do not replace the required text-file persistence with a database.
- Follow the existing file format and persistence architecture.
- Preserve existing records when modifying unrelated features.
- Handle invalid, missing, or corrupted file data appropriately.

## 1.6 Clear Project Design

- Maintain clearly defined user roles, menus/screens, features, and business rules.
- Ensure every implemented feature works according to its intended business rules.
- Keep the architecture consistent across all backend modules.
- Avoid unnecessary duplication and artificial complexity.

## 1.7 Mandatory Compliance Before Completion

Before completing any backend task:

1. Check that no prohibited Java Collections are used.
2. Check that plain arrays and separate counters are used.
3. Check that inheritance and polymorphism remain meaningful.
4. Check that custom exceptions are implemented correctly.
5. Check that text-file persistence and reload work.
6. Check that existing functionality has not been unintentionally broken.
7. Report any requirement that cannot be satisfied.

Never silently violate these restrictions. If a proposed implementation conflicts with them, stop and explain the conflict before proceeding.

---

# 2. Project Architecture and Scope Control

These rules apply to all development tasks.

## 2.1 Understand Before Modifying

- Before modifying code, inspect the existing project structure and understand the relevant modules.
- Read the existing implementation before proposing replacements.
- Identify existing models, services, utilities, APIs, persistence patterns, and shared state.
- Reuse existing architecture whenever appropriate.
- Do not assume a feature is missing without checking the existing implementation.

## 2.2 Reuse Existing Functionality

- Reuse existing models, services, utilities, API endpoints, and shared functionality whenever appropriate.
- Do not duplicate existing functionality.
- Do not introduce unnecessary abstractions, dependencies, or architectural layers.
- Keep naming conventions and coding patterns consistent with the existing project.

## 2.3 Strict Scope Control

- Keep changes limited to the requested task.
- Do not modify unrelated modules, APIs, financial formulas, or persisted data unless explicitly authorized.
- Do not rewrite working functionality simply because a different implementation is preferred.
- Do not remove existing features without explicit approval.
- Do not perform unrelated refactoring during feature implementation.

## 2.4 Before Implementation

Before making significant changes:

1. Explain the current implementation.
2. Identify the problem or missing functionality.
3. List the files and modules that need modification.
4. Explain the proposed implementation.
5. Identify potential effects on existing functionality.

If an existing architecture conflicts with a new requirement, explain the conflict before making structural changes.

## 2.5 After Implementation

- Explain what was changed.
- List the modified and newly created files.
- Report tests and verification results.
- Identify any limitations or unfinished functionality.
- Never claim a feature works if it has not been verified.

---

# 3. Financial Logic Integrity

Financial calculations are core business logic in CommitWise.

The following three formulas are fundamental requirements and must be preserved.

## 3.1 Daily Safe to Spend (DSS)

DSS = (B - C - S) / D

Where:

- B = Current Available Balance
- C = Upcoming Confirmed Commitments before next payday
- S = Reserved Savings / Safety Buffer
- D = Days until next payday

Purpose:

Determines the user's daily spending allowance until the next payday.

## 3.2 Purchase Safety Margin

M(P,d) = min[B_k - R - P_k(d)] for k = d to H

Where:

- B_k = Projected Balance on day k
- R = Minimum Safety Reserve
- P_k(d) = Cumulative Purchase Impact by day k
- H = Forecast Horizon
- d = Planned purchase date

Purpose:

Evaluates whether a planned purchase preserves the user's minimum safety reserve throughout the forecast horizon.

Interpretation:

- M >= 0: Purchase is financially safe.
- M < 0: Purchase creates a potential financial risk.

## 3.3 Earliest Safe Purchase Date

d* = min{d : M(P,d) >= 0}

Purpose:

Determines the earliest date on which the planned purchase becomes financially safe.

## 3.4 Financial Calculation Rules

- All financial calculations must be performed by Java.
- Gemini may analyse transactions, detect patterns, and generate natural-language explanations.
- Gemini must NEVER be the source of financial calculation results.
- Do not ask Gemini to calculate Safe to Spend amounts, projected balances, safety margins, or purchase dates.
- Only CONFIRMED commitments may affect financial calculations.
- Only CONFIRMED salary records may be used as confirmed income in financial calculations.
- PENDING and DISMISSED detection records must never affect financial calculations.
- Do not silently change formula definitions, variables, calculation order, or business rules.
- Handle edge cases such as zero days until payday, insufficient data, negative balances, and missing income information appropriately.
- Do not invent financial data to produce a calculation result.
- If required information is unavailable, report that the calculation cannot be reliably completed.

Do not modify these formulas unless explicitly instructed by the user.

---

# 4. Data Integrity and Demo Rules

CommitWise supports both hackathon demonstrations and future real-world product development.

## 4.1 Mock Data vs Real Data

- Clearly distinguish mock data from real backend data.
- Never label mock data as live bank data.
- Do not silently replace real backend data with mock or seed data.
- Preserve the existing data source and provenance indicators.
- Clearly communicate when the backend is unavailable and mock data is being displayed.

## 4.2 Data Preservation

- Do not delete transaction, account, commitment, salary, or user records unless explicitly authorized.
- Do not reset the entire data directory to solve an isolated problem.
- Preserve existing persisted data when modifying unrelated features.
- Do not overwrite existing records with seed data.
- Do not change text-file formats without checking compatibility with existing records.

## 4.3 Destructive Operations

Before performing any destructive operation:

1. Explain which files or records will be affected.
2. Explain why the operation is necessary.
3. Create backups when appropriate.
4. Obtain explicit user approval before proceeding.

This includes clearing text files, resetting demo data, deleting records, and replacing persisted data.

## 4.4 Detection Lifecycle

For financial detection features such as Salary Detection and Commitment Detection:

- Maintain clear detection states.
- Require user confirmation before detected records become confirmed financial records.
- Prevent duplicate detections.
- Ensure dismissed records are not repeatedly detected without a valid reason.
- Preserve detection history according to the existing architecture.
- Never treat an AI-generated candidate as confirmed financial data.

---

# 5. User Roles and Access Control

- Keep regular user functionality separate from administrative functionality.
- Do not expose administrative operations to regular users.
- Any future Admin Panel must use explicit role-based authorization.
- Do not assume frontend-only role checks are sufficient for backend authorization.
- Administrative APIs must validate authorization on the backend.
- Do not grant administrator privileges to ordinary users by default.
- Do not introduce new user roles or administrative functionality unless requested.

---

# 6. Anti-Slop Design Guidelines

This project uses the [anti-slop](https://github.com/miqdadbadjuber/anti-slop) skill system, installed at `.agents/skills/`.

The rules below bind all frontend UI work in this project to that system.

## 6.1 Skill Routing

When a task creates or modifies frontend UI, read and invoke the relevant installed skill before writing any UI code.

Referencing a skill by name is not applying it: actually read its `SKILL.md` first.

| Task type | Skill to load |
|---|---|
| Core filter: purpose test, rule tiers, Delivery Gate, liveliness dials | `.agents/skills/antislop/SKILL.md` |
| UI, visual, layout, color, components, motion, page performance | `.agents/skills/antislop-ui/SKILL.md` |
| Responsive layout, breakpoints, mobile reflow, tap targets | `.agents/skills/antislop-layoutmobile/SKILL.md` |
| Accessibility: contrast, keyboard, focus, states, affordances | `.agents/skills/antislop-human/SKILL.md` |
| Headlines, CTAs, tone, anti-AI writing, markdown hygiene | `.agents/skills/antislop-copywriting/SKILL.md` |
| Code comment hygiene | `.agents/skills/antislop-code/SKILL.md` |
| Pixel clone or measured design spec from a reference | `.agents/skills/antislop-pixel/SKILL.md` |

Every UI task must load:

1. `antislop` (core).
2. The specialized skill relevant to the task.

The core's Delivery Gate is mandatory before any UI is delivered.

Resolve the usage mode (during/after) according to the core's "Two Usage Modes" section before starting.

## 6.2 Design Requirements

1. Always follow the relevant installed anti-slop skills when creating or modifying frontend UI. The core rules (R-01 to R-40), the Delivery Gate, and the skill checklists are binding for this project.

2. Read and invoke the relevant skill when appropriate. Do not assume that mentioning a skill means it has been applied. Open the `SKILL.md`, run its checklist, and report the Delivery Gate results with evidence.

3. Avoid generic AI-generated designs and repetitive dashboard templates:
   - No default sidebar plus stat-cards plus chart plus table shells.
   - No bento grids.
   - No hero-plus-three-cards landing patterns.
   - No "How It Works" in three steps by default.

4. Establish a distinctive visual identity appropriate for CommitWise and its target users. Direction comes from `DESIGN.md` or from the user. Before building UI without direction, ask for it, or label the result a draft without direction (core rule R-37).

5. Pay attention to typography, spacing, alignment, hierarchy, proportions, and visual consistency. Every design choice needs a written one-line reason (core rule R-31).

6. Avoid unnecessary gradients, excessive rounded cards, glassmorphism, excessive shadows, decorative elements, and meaningless charts. These techniques are allowed only with a stated purpose within their dose caps (R-01, R-10 to R-14, R-19, R-22).

7. Every component must serve a clear functional or visual purpose. Buttons must perform real actions. Navigation links must lead somewhere meaningful. Sections must exist because their content is needed (R-24, R-26, C-3).

8. Prioritise usability, accessibility, and responsive layouts:
   - WCAG AA contrast must be computed, not eyeballed (R-25).
   - Keyboard operability must be supported (R-32).
   - Semantics and affordances must be clear (R-39).
   - Empty, loading, and error states must be handled (R-27).
   - Mobile layouts must reflow with zero horizontal overflow (R-03).

9. Maintain a consistent design system across all pages:
   - One palette of 2-3 core colors plus one accent.
   - A deliberate type scale.
   - A defined spacing system.
   - A defined radius system.

10. Review the finished UI critically and improve anything that looks generic, repetitive, or poorly designed. Then re-run the Delivery Gate.

A design is complete only when it passes every applicable gate item.

## 6.3 Boundaries

- Reference the skills by path as shown above; never copy their contents into this file.
- Do not modify or delete files under `.agents/skills/`.
- The skills apply to UI, copy, code comments, and reviews of those.
- Backend, data, infrastructure, and test-only work are out of scope for anti-slop UI skill requirements.
- Backend tasks must still follow all Mandatory Java Backend Coding Restrictions and Project Architecture rules.

---

# 7. General AI Agent Behaviour

These rules apply to every AI coding agent working on CommitWise.

1. Follow the user's explicit instructions and requested scope.
2. Do not make assumptions about unconfirmed requirements.
3. Ask for clarification when an important requirement is ambiguous.
4. Do not silently remove, replace, or redesign existing functionality.
5. Do not fabricate test results, API responses, detection records, or financial data.
6. Distinguish clearly between implemented, partially implemented, mocked, and unimplemented functionality.
7. Prioritise correctness, maintainability, and practical usefulness over unnecessary complexity.
8. Explain important trade-offs before making changes that affect architecture or business logic.
9. Do not claim completion until the relevant verification has been performed.
10. When a task is completed, provide a concise implementation report including changes, tests, and remaining limitations.
