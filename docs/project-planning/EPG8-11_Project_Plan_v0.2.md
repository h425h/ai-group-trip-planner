# TripDump Project Plan
## Gantt Chart and Division of Roles

**Course:** ELEC5619 Object-Oriented Application Frameworks  
**Project:** TripDump – Collaborative Trip Planner  
**Document Version:** **v0.2**  
**Status:** Initial team draft for review  
**Last Updated:** 30 August 2026  

> **Important:** This role allocation is an initial proposal only. Responsibilities are **not fixed** and may be freely adjusted, exchanged, shared, or rebalanced by team members as the project progresses. The final allocation should reflect actual contribution and sprint priorities.

---

## 1. Planning Principle

ELEC5619 requires the project backend to be implemented using **Spring Boot**.  
For this reason, Spring Boot development should be treated as a **shared team responsibility**, rather than being assigned to only one or two members.

The proposed principle for v0.2 is:

> **Every team member should have at least one identifiable Spring Boot contribution.**

This does not mean that every member must contribute equally to every backend layer. Instead, each member should own or contribute to a Spring-related task appropriate to their primary role.

This approach:
- distributes backend knowledge across the team;
- gives each member clearer technical contribution evidence;
- reduces dependency on a single backend developer;
- helps all members prepare for tutor Q&A;
- better reflects the object-oriented application framework focus of the course.

---

## 2. Project Timeline

![TripDump Project Gantt Chart](TripDump_Gantt_Chart.png)

### Proposed Semester Schedule

| Phase / Task | Planned Period | Main Outcome |
|---|---|---|
| Sprint 0: Setup, README and JIRA | Weeks 2–3 | Repository, project documentation and task-management structure |
| Requirements and Object-Oriented Analysis | Weeks 3–4 | Requirements, actors, use cases and domain understanding |
| Sprint 1 Prototype and Live Demo | Weeks 4–5 | Working prototype, sprint backlog and live demonstration |
| Finalise Project Proposal | Weeks 5–6 | Final proposal ready for submission |
| Spring Boot Backend Foundation | Weeks 4–6 | Application structure, controllers, services and REST API foundation |
| Database and JPA Persistence | Weeks 5–7 | Entities, repositories, relationships and persistence layer |
| Authentication and Trip Management | Weeks 6–8 | User access, trip creation and membership management |
| Itinerary, Voting and Expense Features | Weeks 7–9 | Core collaborative trip-planning functionality |
| AI-Assisted Text Parsing and Calendar Export | Weeks 8–10 | AI parsing integration and calendar-compatible export |
| Frontend Integration | Weeks 7–11 | Connect UI components to backend APIs |
| Integration Testing and Bug Fixing | Weeks 10–12 | Integrated system validation and issue resolution |
| Final Documentation and Demo Preparation | Weeks 12–13 | Final report, documentation and demonstration preparation |

---

## 3. Proposed Division of Roles — v0.2

### Salma — Project Management, Requirements & Membership Feature

**Primary responsibilities**
- Manage JIRA, sprint planning and task allocation.
- Track progress, deadlines and sprint status.
- Coordinate team meetings and project communication.
- Maintain and refine project requirements.
- Support proposal, retrospective and project documentation.
- Ensure project tasks and individual contributions are recorded clearly.

**Spring Boot contribution**
- Own or co-own the **Trip Membership / Invitation** backend feature.
- Implement or support:
  - `TripMember` entity updates;
  - membership/invitation service logic;
  - selected REST endpoints for joining or inviting members.
- Participate in backend integration and tutor Q&A preparation.

This gives Salma a concrete development contribution while keeping project-management responsibilities manageable.

---

### Abdulrahman — Frontend & UI Lead + API Integration

**Primary responsibilities**
- Lead frontend and UI development.
- Maintain and extend the current TripDump prototype.
- Design key screens, flows and user interactions.
- Improve UI/UX consistency across the application.
- Connect frontend components to backend REST APIs.
- Coordinate frontend requirements with backend developers.

**Spring Boot contribution**
- Implement or co-implement selected REST controllers required by the frontend.
- Participate in API contract design.
- Support end-to-end integration between UI and backend services.
- Own one lightweight API integration path from controller to UI.

---

### Harry — Backend & Core Services Lead

**Primary responsibilities**
- Lead the Spring Boot backend architecture.
- Develop core REST APIs and service-layer logic.
- Implement authentication and trip-management functionality.
- Maintain controller/service separation and backend code structure.
- Coordinate backend API contracts with frontend development.
- Support backend code review and integration.

**Spring Boot contribution**
- Primary ownership of backend framework structure.
- Implement core controllers, services and business logic.
- Support other members when implementing their Spring features.

---

### Tom — Database, Persistence & AI Services

**Primary responsibilities**
- Design domain entities and database relationships.
- Implement JPA/Hibernate persistence.
- Develop repositories and persistence-related service logic.
- Integrate the AI-assisted text parsing service.
- Support backend integration, testing and technical documentation.
- Maintain consistency between the object model, database model and REST API.

**Spring Boot contribution**
- Implement JPA entities and Spring Data repositories.
- Develop selected Spring services and REST endpoints related to persistence and AI integration.
- Support database-backed service logic and integration testing.

---

### Harsh — Backend Feature Development & QA

**Primary responsibilities**
- Own one or more complete application features.
- Prepare test cases and acceptance checks.
- Track defects and support bug fixing.
- Validate integrated features before sprint demonstrations.
- Support system-level testing and feature documentation.

**Spring Boot contribution**
- Own at least one complete backend feature, preferably one of:
  - Voting;
  - Expense Tracking;
  - Calendar Export.
- Implement the feature across the relevant layers where practical:
  - Entity / model;
  - Repository;
  - Service;
  - Controller.
- Participate in integration testing with frontend and persistence components.

---

## 4. Shared Spring Boot Responsibility Matrix

| Team Member | Primary Role | Minimum Identifiable Spring Boot Contribution |
|---|---|---|
| **Salma** | Project Management & Requirements | Trip membership / invitation feature |
| **Abdulrahman** | Frontend & UI Lead | Selected REST controller + frontend API integration |
| **Harry** | Backend Lead | Core services, authentication, trip management |
| **Tom** | Database & AI | JPA entities, repositories, persistence services, AI service |
| **Harsh** | Feature Development & QA | End-to-end backend feature such as voting / expense / calendar |

### Backend Layer Coverage

| Spring Boot Area | Main Owner(s) | Supporting Members |
|---|---|---|
| Application structure | Harry | Tom, Abdulrahman, Harsh |
| REST Controllers | Harry | Abdulrahman, Salma, Tom, Harsh |
| Service / Business Logic | Harry | Tom, Salma, Harsh |
| JPA Entities & Repositories | Tom | Harry, Salma, Harsh |
| Authentication | Harry | Tom |
| Trip Membership / Invitations | Salma | Harry, Tom |
| Frontend ↔ API Integration | Abdulrahman | Harry, Tom |
| Voting / Expense / Calendar Feature | Harsh | Harry, Tom |
| AI Parsing Service | Tom | Harry |
| Integration Testing | Tom, Harsh | All members |

---

## 5. Collaboration Principle

The roles in **v0.2 are intentionally flexible**.

Team members may:
- exchange responsibilities;
- share tasks across roles;
- take ownership of additional features;
- rebalance work between frontend and backend;
- change the proposed Spring Boot feature ownership;
- adjust responsibilities based on sprint workload, technical difficulty, availability, and actual contribution.

The only recommended team-level principle is:

> **All members should make at least one meaningful and identifiable contribution to the Spring Boot backend during the project.**

This contribution can be a controller, service, repository, entity, API integration, or a complete backend feature.

The final proposal should reflect the most accurate version of the team's actual responsibilities at the time of submission.

---

## 6. Suggested Repository Location

```text
ELEC5619_Practical02_Group_8/
├── README.md
├── docs/
│   └── project-planning/
│       ├── EPG8-11_Project_Plan_v0.2.md
│       └── TripDump_Gantt_Chart.png
└── ...
```

The Gantt chart and role allocation can also be copied into the final Project Proposal under:

```text
Project Management
├── Project Timeline / Gantt Chart
└── Team Roles and Responsibilities
```

---

## 7. Version History

| Version | Date | Description |
|---|---|---|
| **v0.1** | 30 Aug 2026 | Initial proposed Gantt chart and flexible role allocation |
| **v0.2** | 30 Aug 2026 | Updated role allocation so every member has an identifiable Spring Boot contribution |
