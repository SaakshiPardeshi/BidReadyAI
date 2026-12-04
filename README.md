# BidReady AI

**AI-Powered Integrated Bid Eligibility, Tender Compliance, Document Verification, Risk Assessment & Procurement Decision-Support Platform**

Built as an enterprise full-stack Java 25 platform combining deterministic rule evaluation, cross-document consistency checking, evidence-grounded RAG (`pgvector`), tamper-evident SHA-256 hash-chained auditing, and Vaadin 25 workflows.

---

## Technology Stack

- **Runtime:** Java 25 LTS (`jdk-25.0.5.0.3`, Virtual Threads enabled)
- **Backend Framework:** Spring Boot 4.2.0 (Spring Security 7.2, Spring Data JPA / Hibernate 7.4 `ddl-auto=validate`, Flyway SQL)
- **Web UI:** Vaadin Flow 25.3.6 (Server-side Java UI with role-aware navigation & split 3-pane review workspace)
- **Database & Vector Store:** PostgreSQL 16 + `pgvector` (`V1__core_schema.sql` — 32 relational tables + vector store)
- **Document & OCR Pipeline:** Apache PDFBox 3.0.3, Apache Tika 3.0.0, Tess4J 5.13.0 (automatic eng tessdata bootstrap), OpenPDF 2.0.3
- **AI & RAG Integration:** Spring AI 2.1.0 (OpenAI / Gemini OpenAI-compatible endpoints via env vars; automatic grounded deterministic fallback when `AI_API_KEY` is unset)

---

## Quick Start (Local Development)

### 1. Start PostgreSQL + `pgvector`
```bash
docker compose up -d postgres
```

### 2. Configure Environment (Optional Cloud LLM)
```bash
cp .env.example .env
# Edit .env with your OpenAI or Gemini API key if enabling live LLM calls.
# Without AI_API_KEY, BidReady AI runs offline using DeterministicFallbackExtractor & scoped evidence retrieval.
```

### 3. Run the Application (with Demo MSME Showcase Dataset)
On Windows PowerShell:
```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.5.0.3"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=demo"
```
Then open: `http://localhost:8080`

---

## Full Containerized Deployment (Docker Compose)

```bash
docker compose up --build
```
Starts both `bidready-pgvector` (PostgreSQL 16 + `pgvector`) and `bidready-app` (Vaadin production bundle + Spring Boot JAR running with `SPRING_PROFILES_ACTIVE=demo`).

---

## Demo Accounts (Dev / Demo Profiles Only)

| Role | Email | Password | Capabilities |
| :--- | :--- | :--- | :--- |
| `SYSTEM_ADMIN` | `admin@bidready.local` | `Admin@12345` | User management, integration config, all operational tools |
| `PROCUREMENT_OFFICER` | `officer@bidready.local` | `Officer@12345` | Tenders, requirement review gate, 3-pane workspace, overrides, final decisions, PDF reports |
| `VERIFICATION_ANALYST` | `analyst@bidready.local` | `Analyst@12345` | Evidence inspection, cross-document resolution, copilot Q&A |
| `BIDDER` | `bidder@bidready.local` | `Bidder@12345` | Digital Twin (`Aarav GridTech Solutions Pvt. Ltd.`), document vault, readiness simulation, gap closure |
| `AUDITOR` | `auditor@bidready.local` | `Auditor@12345` | Read-only audit trail, cryptographic hash-chain integrity verifier, evidence lineage |

---

## Automated Verification & Documentation

Run the complete unit and integration test suite against PostgreSQL:
```powershell
$env:JAVA_HOME = "C:\Program Files\Java\jdk-25.0.5.0.3"
.\mvnw.cmd test
```

### Detailed Architecture & Evaluation Docs
- [Architecture & Security Design](docs/ARCHITECTURE_AND_SECURITY.md)
- [Database Schema & ER Design](docs/DATABASE_DESIGN.md)
- [20-Scenario Evaluation & Benchmark](docs/EVALUATION_AND_BENCHMARK.md)
- [Project Milestone Tracker](docs/PROJECT_TRACKER.md)

---

## Governance & Integrity Commitments
- **No Autonomous Disqualification:** Deterministic rules and AI extraction provide transparent evidence and scores; only authorized human procurement officers issue final decisions.
- **No Fabricated Portal Verification:** All 14 Layer-3 connectors (`GEM`, `UDYAM`, `GSTN`, `PAN`, `MCA21`, `DPIIT`, `NSIC`, `EPFO`, `ESIC`, `DIGILOCKER`, `BIS`, `OEM`, `MII`, `DEBARMENT`) execute in honest `DEMO_SIMULATED` mode unless explicitly configured with live credentials.
- **Tamper-Evident Audit Trail:** Sequential SHA-256 hash chaining (`audit_events`) detects any unauthorized DB modification via `/api/audit/verify-integrity`.
