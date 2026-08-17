# TripDump

### ELEC5619 Object-Oriented Application Frameworks

**Practical 02 — Group 8 | Semester 2, 2026**

TripDump is a collaborative travel planning web application that allows groups of travellers to organise itineraries, make shared decisions, track expenses, and manage travel information in one place.

---

## Problem Statement

Planning a group trip often requires travellers to coordinate information across multiple tools, such as group chats, spreadsheets, booking websites, notes, and calendars.

This makes it difficult for group members to:

* maintain a single up-to-date itinerary;
* coordinate activities and travel arrangements;
* make shared decisions;
* track shared expenses; and
* convert scattered travel information into structured plans.

**TripDump aims to solve this problem by providing one shared platform where trip members can collaboratively organise and manage their trip.**

---

## Key Requirements

### 1. User Authentication

The system shall allow users to:

* register an account;
* log in securely; and
* access trips in which they are members.

### 2. Shared Trip Management

The system shall allow users to:

* create a trip;
* specify destination and travel dates;
* invite other users; and
* manage trip membership.

### 3. Collaborative Itinerary

The system shall allow trip members to collaboratively create and maintain a day-by-day itinerary.

Users shall be able to add travel items including:

* activities;
* restaurants;
* accommodation;
* transport; and
* other travel arrangements.

Each itinerary item may contain information such as location, date, time, category, description and estimated cost.

### 4. Group Voting

The system shall allow trip members to vote on proposed itinerary items to support collaborative decision-making.

### 5. Shared Expense Tracking

The system shall allow users to:

* record trip expenses;
* identify who paid;
* select participating members; and
* calculate how expenses should be divided between participants.

### 6. Calendar Export

The system shall allow confirmed itinerary information to be exported in a calendar-compatible format for use with external calendar applications.

### 7. AI-Assisted Text Parsing

The system shall allow users to paste unstructured travel information and use an AI-assisted parser to extract suggested fields such as:

* location;
* date and time;
* category; and
* estimated cost.

AI-generated information must be reviewed and confirmed by the user before being added to the itinerary.

For example:

> Dinner at Bennelong, Sydney Opera House, Friday 7:30 PM. Around $120 per person.

The system may extract:

* **Activity:** Dinner at Bennelong
* **Location:** Sydney Opera House
* **Time:** Friday, 7:30 PM
* **Category:** Restaurant
* **Estimated Cost:** $120 per person

---

## Project Scope

The core semester project focuses on building a full-stack collaborative travel planning application.

### Core Scope

* user registration and authentication;
* shared trip creation and membership;
* collaborative itinerary management;
* travel item management;
* group voting;
* shared expense tracking and splitting;
* calendar export;
* AI-assisted text parsing;
* persistent database storage; and
* dynamic web user interface.

### Optional Stretch Goals

The following features are outside the core scope and will only be considered if time permits:

* screenshot or image parsing;
* automatic itinerary generation;
* route optimisation;
* real-time flight integrations;
* real-time hotel integrations;
* booking platform integrations; and
* advanced AI recommendation systems.

---

## Proposed Technology Stack

### Backend

* Java
* Spring Boot
* Spring Web / REST API
* Spring Data JPA
* Spring Security

### Frontend

* Dynamic web frontend
* REST API communication with the backend

### Database

* Relational database
* JPA / Hibernate persistence

### AI Integration

* External LLM/API for structured travel-text extraction
* Human confirmation before AI-generated information is persisted

### Development and Project Management

* Git / GitHub
* Maven or Gradle
* JIRA
* Postman
* IntelliJ IDEA / VS Code

---

## High-Level Architecture

```text
+---------------------------+
|        Web Client         |
|      Dynamic Frontend     |
+-------------+-------------+
              |
              | REST / HTTP
              v
+---------------------------+
|    Spring Boot Backend    |
|                           |
|  Controller Layer         |
|          |                |
|  Service Layer            |
|          |                |
|  Domain / Business Logic  |
|          |                |
|  Repository Layer         |
+------+---------------+----+
       |               |
       |               | API
       v               v
+-------------+   +------------------+
| Relational  |   | AI / LLM        |
| Database    |   | Parsing Service  |
+-------------+   +------------------+
```

---

## Initial Domain Model

The main domain entities are expected to include:

* `User`
* `Trip`
* `TripMember`
* `ItineraryDay`
* `ItineraryItem`
* `Vote`
* `Expense`
* `ExpenseParticipant`

The detailed relationships and database schema will be refined during the design and implementation stages.

---

## Example User Flow

1. A user registers and logs in.
2. The user creates a trip.
3. Other travellers are invited to join.
4. Members collaboratively create itinerary items.
5. A member may paste unstructured travel information into the AI parser.
6. TripDump extracts suggested structured fields.
7. The user reviews and confirms the result.
8. Members vote on proposed activities.
9. Shared expenses are recorded and split.
10. Confirmed itinerary information can be exported to a calendar.

---

## Design Principles

### Object-Oriented Design

The backend will represent key application concepts using clear domain objects with appropriate responsibilities and relationships.

### Separation of Concerns

The system will separate:

* presentation;
* controller/API logic;
* business logic;
* persistence; and
* external AI services.

### User-Controlled AI

AI output is treated as a suggestion rather than authoritative data. Users must confirm extracted information before it is stored.

### Maintainability

Components should remain modular and loosely coupled so the application can be extended without unnecessary changes to unrelated parts of the system.

---

## Project Status

The proposed scope has been discussed with the ELEC5619 teaching team and approved for development.

The team is currently completing **Sprint 0**, including:

* requirements definition;
* system architecture;
* domain modelling;
* database planning;
* repository setup; and
* Sprint 0 backlog planning.

---

## Team

**ELEC5619 Practical 02 — Group 8**

* Guopeng Tan
* Salma Alhusban
* Abdulrahman Ababneh

---

## Repository

**GitHub Organisation:**
`2026S2-Object-Oriented-App-Frameworks`

**Repository:**
`ELEC5619_Practical02_Group_8`

---

## Academic Project

TripDump is developed as an academic project for **ELEC5619 Object-Oriented Application Frameworks** at The University of Sydney.

## Team Roles and Responsibilities

* **Salma**
* **Harry**
* **Tom**
* **Abdulrahman**
* **Harsh**

•⁠  ⁠*Project Management & JIRA* **(Salma)**

  * Manage Sprint planning and JIRA tasks
  * Track progress and deadlines
  * Coordinate team meetings and task allocation

•⁠  ⁠*Backend & REST API* **(Abdulrahman)**

  * Develop Spring Boot backend
  * Implement business logic and REST APIs
  * Work on authentication and core backend services

•⁠  ⁠*Frontend & UI* **(Abdulrahman)**

  * Develop the web frontend
  * Design main pages and user interactions
  * Connect frontend components to backend APIs

•⁠  ⁠*Database & AI Integration* **(Tom, Abdulrahman)**

  * Design database entities and relationships
  * Implement JPA/Hibernate persistence
  * Integrate the AI-assisted text parsing API

•⁠  ⁠*Testing & Documentation* **(Tom)**

  * Prepare and maintain project documentation
  * Manage GitHub structure and integration
  * Coordinate testing, bug tracking and quality checks
