# CommitWise — AI-Powered Personal Finance Management System

CommitWise is an AI-powered personal finance management system designed to help users make smarter financial decisions, manage financial commitments, and avoid unexpected cash-flow shortages.

Unlike traditional expense trackers that mainly record past spending, CommitWise focuses on **proactive financial planning** by calculating how much users can safely spend while accounting for upcoming commitments and expected income.

---

# 🚀 Live Demo

| Platform | Link |
|---|---|
| **User Website** | https://fophackathon.vercel.app/ |
| **Admin Panel** | https://fophackathon.vercel.app/admin |

**Admin Password:** `123`

> [!IMPORTANT]
> **SIMULATOR MODE IS A MUST!**
>
> Real bank APIs are not available for this demonstration. CommitWise provides an Admin Panel that allows users to simulate bank accounts, transactions, and financial scenarios.
>
> Before exploring the User Website, you MUST:
>
> 1. Open the [Admin Panel](https://fophackathon.vercel.app/admin).
> 2. Enter the admin password: `123`.
> 3. Navigate to the Simulator section.
> 4. Apply a demo scenario, such as **Healthy Finances**.
> 5. Open the [User Website](https://fophackathon.vercel.app/).
> 6. Explore CommitWise using the generated simulated financial data.
>
> Without applying a demo scenario, the simulator may not contain the financial data needed to demonstrate the main features.

---

# 📑 Table of Contents

- [Project Overview](#-project-overview)
- [Key Features](#-key-features)
- [Core Financial Formulas](#-core-financial-formulas)
- [User Navigation Guide](#-user-navigation-guide)
- [Admin Panel Guide](#-admin-panel-guide)
- [Technology Stack](#-technology-stack)
- [System Architecture](#-system-architecture)
- [Java Programming Concepts](#-java-programming-concepts)
- [How to Run Locally](#-how-to-run-locally)
- [Environment Variables](#-environment-variables)
- [Deployment](#-deployment)
- [Limitations](#-limitations)

---

# 📌 Project Overview

CommitWise addresses a common personal finance problem: knowing how much money is actually safe to spend after accounting for upcoming financial obligations.

Having money in a bank account does not necessarily mean that all of it is available for spending. Users may still need to pay loan instalments, subscriptions, bills, and other recurring commitments before receiving their next income.

CommitWise provides a centralized platform for managing multiple simulated bank accounts, monitoring transactions, detecting recurring financial commitments, and understanding future cash flow.

By integrating **Google Gemini AI**, the system analyses transaction history to identify potential recurring commitments and regular income sources, such as salary payments.

Users can review and confirm AI-generated detections before they affect their financial calculations.

At its core, CommitWise uses a Java-based **Safe to Spend Engine** to calculate daily spending allowances, evaluate planned purchases, and identify the earliest safe purchase date.

The goal is to move beyond basic expense tracking and help users make better financial decisions before spending their money.

---

# ✨ Key Features

## 1. Daily Safe to Spend

Daily Safe to Spend (DSS) calculates how much money users can safely spend each day until their next eligible payday.

It considers:

- Current available balance across connected accounts.
- Upcoming confirmed financial commitments.
- User-defined minimum safety buffer.
- Days remaining until the next eligible payday.

The result helps users understand their actual daily spending capacity instead of relying only on their total bank balance.

## 2. Purchase Safety Check

Users can enter a planned purchase and its amount to evaluate whether it is financially safe.

The system considers:

- Current projected financial position.
- Upcoming confirmed commitments.
- Future projected balances.
- Minimum safety reserve.
- The impact of the planned purchase.

The result helps users understand whether they can afford the purchase without putting their future cash flow at risk.

If the purchase is not safe today, CommitWise can identify the earliest date when it becomes financially safe.

## 3. AI-Powered Commitment Detection

Gemini AI analyses transaction history to identify potential recurring expenses, including:

- Loan repayments.
- Subscriptions.
- Utility bills.
- Other recurring payments.

Detected commitments remain pending until users review and confirm them.

Only confirmed commitments are included in the financial calculations.

**Important — Gemini API Availability:**

Commitment Detection relies on the availability of the configured Gemini AI model. If the model is temporarily experiencing high demand, service overload, or API unavailability, detection requests may fail temporarily.

Users may need to wait and retry later. A temporary Gemini service failure does not necessarily mean that the API key is invalid.

## 4. AI-Powered Income Detection

Gemini AI analyses transaction history to identify potential recurring income sources, such as:

- Monthly salary.
- Regular income payments.
- Other recurring income sources.

Users must confirm detected income sources before they become part of their confirmed financial records.

This feature is particularly important because confirmed income helps CommitWise estimate upcoming payday information and calculate Daily Safe to Spend.

**Important — Gemini API Availability:**

Income Detection depends on the availability of the configured Gemini AI model.

If the model is temporarily experiencing high demand, service overload, or API unavailability, Income Detection may fail temporarily and no new detection results will be saved.

For example, Gemini may return an HTTP 503 UNAVAILABLE error when the model is experiencing high demand.

If this happens:

1. Wait for the Gemini service to become available again.
2. Retry Income Detection later.
3. Check the existing confirmed income records, which remain separate from pending detections.

This does not necessarily mean that the API key is invalid or that existing financial records have been lost.

## 5. Multiple Bank Account Management

CommitWise supports multiple simulated bank accounts within one financial overview.

Users can:

- View account balances.
- Add simulated bank accounts.
- Manage account information.
- Disconnect and reconnect accounts.
- Remove accounts.

Disconnected accounts are excluded from active spending calculations. Removing an account archives it while preserving historical transaction references.

**Note:** Bank accounts are simulated. CommitWise does not retrieve real banking information.

## 6. Financial Overview and Transaction Tracking

The Money page provides an overview of financial activity, including:

- Total income.
- Total expenses.
- Net cash flow.
- Transaction history.
- Spending categories.
- Financial activity breakdown.

Users can review past transactions and filter financial activity by category.

## 7. Income and Commitments Management

CommitWise provides dedicated management pages for income sources and financial commitments.

Users can:

- View confirmed income sources.
- Review pending income detections.
- Confirm or dismiss detected income.
- View confirmed recurring commitments.
- Review pending commitment detections.
- Confirm or dismiss detected commitments.

This ensures that AI-generated suggestions do not automatically affect important financial calculations without user confirmation.

## 8. Admin Simulator

Since real bank APIs are unavailable, CommitWise includes an Admin Simulator for demonstration purposes.

Administrators can:

- View simulator status.
- Apply predefined financial scenarios.
- Generate simulated accounts and transactions.
- Demonstrate different financial situations.
- Reset simulator data.

Available demo scenarios include:

| Scenario | Description |
|---|---|
| Healthy Finances | Demonstrates a relatively healthy financial situation. |
| Low Balance Before Payday | Demonstrates limited spending capacity before the next payday. |
| Multiple Income Sources | Demonstrates multiple recurring income sources. |
| Commitment Pressure | Demonstrates the impact of financial commitments. |
| Clustered Repayment Dates | Demonstrates multiple commitments occurring close together. |

**Important:** Reset Simulator clears simulator data completely. It does not automatically restore the default scenario. Apply a scenario again to reload demo data.

---

# 🧮 Core Financial Formulas

CommitWise uses three interconnected financial formulas as part of its Safe to Spend Engine.

All core financial calculations are handled by the Java backend rather than delegated to Gemini AI.

## 1. Daily Safe to Spend (DSS)

\[
DSS = \frac{B-C-S}{D}
\]

**Variables:**

| Variable | Meaning |
|---|---|
| B | Current Available Balance |
| C | Upcoming Confirmed Commitments before next payday |
| S | Minimum Safety Buffer |
| D | Days Until Next Payday |

**Purpose:**

Calculates the amount users can safely spend per day while reserving enough money for upcoming commitments and their minimum safety buffer.

## 2. Purchase Safety Margin

\[
M(P,d)=\min_{k=d}^{H}[B_k-R-P_k(d)]
\]

**Variables:**

| Variable | Meaning |
|---|---|
| Bₖ | Projected Balance on Day k |
| R | Minimum Safety Reserve |
| Pₖ(d) | Cumulative Purchase Impact by Day k |
| H | Forecast Horizon |
| d | Planned Purchase Date |

**Result:**

- M ≥ 0: The purchase is financially safe.
- M < 0: The purchase creates a potential financial risk.

**Purpose:**

Evaluates whether a planned purchase can be made without causing the projected balance to fall below the minimum safety reserve throughout the forecast horizon.

## 3. Earliest Safe Purchase Date

\[
d^*=\min\{d:M(P,d)\geq0\}
\]

**Variables:**

| Variable | Meaning |
|---|---|
| d* | Earliest Safe Purchase Date |
| M(P,d) | Purchase Safety Margin on Date d |

**Purpose:**

Identifies the earliest date when a planned purchase becomes financially safe.

Instead of simply telling users that they cannot afford something, CommitWise helps them understand when they may be able to afford it.

## How the Three Formulas Work Together

| Formula | Main Question |
|---|---|
| Daily Safe to Spend | How much can I safely spend today? |
| Purchase Safety Margin | Can I safely buy this item? |
| Earliest Safe Purchase Date | If not today, when can I buy it? |

Together, these formulas transform financial tracking into proactive spending guidance.

**Role of Gemini AI:** Gemini assists with transaction analysis, recurring income and commitment detection, and financial explanations. It does not calculate DSS or Purchase Safety Margin. The Java-based Safe to Spend Engine handles the core financial calculations.

---

# 🧭 User Navigation Guide

The main navigation contains five sections:

`Today | Check | Money | Commitments | Accounts`

## 1. Today

The main financial dashboard.

Users can:

- View Daily Safe to Spend.
- Understand their current spending capacity.
- Review upcoming commitments.
- Check next payday information.
- View account balances.
- Access the Purchase Check feature.

**Recommended:** Start here to understand your current financial position.

## 2. Check

Evaluate planned purchases before spending.

Steps:

1. Open the Check page.
2. Enter the planned purchase name.
3. Enter the purchase amount.
4. Submit the purchase check.
5. Review the safety result and financial explanation.
6. Review alternative purchase timing if available.

The result helps users understand the financial impact of a planned purchase.

## 3. Money

Review overall financial activity.

Users can:

- View income and expenses.
- Understand net cash flow.
- Review transaction history.
- Explore spending categories.
- Filter transactions by category.

## 4. Commitments

Manage recurring financial obligations.

Users can:

- Review confirmed commitments.
- View pending AI detections.
- Confirm detected commitments.
- Dismiss incorrect detections.
- Monitor upcoming repayment obligations.

Only confirmed commitments affect the core financial calculations.

## 5. Accounts

Manage simulated bank accounts.

Users can:

- View connected bank accounts.
- Review individual account balances.
- Add accounts.
- Disconnect or reconnect accounts.
- Remove accounts.

Remember that all accounts and balances in the demo are simulated.

---

# 🔐 Admin Panel Guide

The Admin Panel is used to manage the demonstration environment.

**Admin URL:** https://fophackathon.vercel.app/admin

**Admin Password:** `123`

## How to Access the Admin Panel

1. Open the Admin Panel.
2. Enter password `123`.
3. Access the Simulator section.
4. Select a predefined demo scenario.
5. Apply the scenario.
6. Return to the User Website to explore the generated data.

## How to Reset the Simulator

1. Open the Admin Panel.
2. Navigate to the Simulator section.
3. Select Reset Simulator.
4. Confirm the reset action.
5. The simulator data will be cleared.

To demonstrate CommitWise again, apply a demo scenario after resetting.

---

# 🛠 Technology Stack

| Component | Technology |
|---|---|
| Frontend Framework | Next.js |
| Frontend Library | React |
| Programming Language | TypeScript |
| Backend Framework | Java Spring Boot |
| Backend Build Tool | Maven |
| AI Provider | Google Gemini API |
| Configured Gemini Model | `gemini-3.1-flash-lite` |
| Data Persistence | Text-file-based storage |
| Frontend Hosting | Vercel |
| Backend Hosting | Render |

The Gemini model is configurable through the `GEMINI_MODEL` environment variable.

**Note:** Gemini model availability depends on Google's service capacity. A configured model may temporarily experience high demand or service overload.

---

# 🏗 System Architecture

CommitWise uses a frontend-backend architecture.

**Frontend — Next.js**

Handles:

- User interface.
- Navigation.
- Financial dashboards.
- Transaction and account management screens.
- Purchase evaluation interface.
- Communication with backend APIs.

**Backend — Java Spring Boot**

Handles:

- Financial business logic.
- User and account management.
- Transaction processing.
- Commitment and income management.
- Safe to Spend calculations.
- Purchase safety evaluation.
- Simulator operations.
- File-based data persistence.
- Gemini API integration.

**Gemini AI**

Assists with:

- Recurring transaction analysis.
- Commitment detection.
- Income detection.
- Financial explanations.

Gemini API requests depend on external model availability. Temporary service overload may interrupt AI-powered detection.

**Safe to Spend Engine**

Handles deterministic financial calculations using confirmed financial records and predefined business rules.

### Data Flow

1. Users interact with the Next.js frontend.
2. The frontend sends API requests to the Spring Boot backend.
3. The backend processes business rules and retrieves stored financial records.
4. Gemini AI is called when AI-powered transaction analysis is required.
5. The Java financial engine performs the actual financial calculations.
6. Results are returned to the frontend for display.

---

# ☕ Java Programming Concepts

The backend incorporates object-oriented programming and fundamental Java programming concepts.

## 1. Inheritance

Uses inheritance to establish relationships between related classes and reuse shared behaviour.

## 2. Polymorphism

Allows different object types to implement or override shared behaviours through common parent types or interfaces.

## 3. Array-Based Storage

Uses plain Java arrays with separate counters for object storage instead of Java Collections Framework classes such as `ArrayList` and `HashMap`.

## 4. Custom Exception Handling

Implements custom exceptions to handle application-specific errors and invalid operations.

## 5. File I/O

Uses text-file-based persistence to save and reload application records.

## 6. Separation of Responsibilities

Organizes application logic into appropriate controllers, services, models, and storage components.

---

# 💻 How to Run Locally

## Prerequisites

Install the following:

- Java JDK 25.
- Node.js and npm.
- Git.
- A Gemini API key for AI-powered detection features.

Verify your installations:

```bash
java -version
node -v
npm -v
git --version
```

## 1. Clone the Repository

```bash
git clone https://github.com/mrlegend4/fophackathon.git
cd fophackathon
```

## 2. Configure the Backend

Navigate to the backend directory:

```bash
cd backend
```

Configure the required backend environment variables according to the actual backend configuration.

Example configuration:

```env
GEMINI_API_KEY=your_gemini_api_key
GEMINI_MODEL=gemini-3.1-flash-lite
COMMITWISE_ADMIN_KEY=your_admin_key
COMMITWISE_DATA_DIR=./data
```

Use the exact environment-variable names supported by the backend configuration.

Never commit real API keys or passwords to GitHub.

Run the backend using the Maven wrapper:

```powershell
.\mvnw.cmd spring-boot:run
```

The backend should be available at:

```text
http://localhost:8080
```

Health endpoint:

```text
http://localhost:8080/api/health
```

## 3. Configure the Frontend

Open a second terminal and navigate to the project root.

Install dependencies:

```bash
npm install
```

Create a `.env.local` file in the project root:

```env
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080/api
```

## 4. Start the Frontend

Run:

```bash
npm run dev
```

The frontend should be available at:

```text
http://localhost:3000
```

## 5. Run Both Applications Together

Both applications must run simultaneously:

| Application | Command | URL |
|---|---|---|
| Backend | `.\mvnw.cmd spring-boot:run` | http://localhost:8080 |
| Frontend | `npm run dev` | http://localhost:3000 |

Open the frontend in your browser to start using CommitWise.

**Note:** The backend's actual environment-variable loading mechanism must be followed. A `.env` file is not automatically loaded by Spring Boot unless the application or its runtime explicitly supports it.

---

# 🔑 Environment Variables

The following variables are used by the deployment configuration.

| Variable | Purpose | Location |
|---|---|---|
| `NEXT_PUBLIC_API_BASE_URL` | Backend API base URL | Frontend |
| `GEMINI_API_KEY` | Gemini API authentication | Backend |
| `GEMINI_MODEL` | Gemini model selection | Backend |
| `COMMITWISE_ADMIN_KEY` | Admin API authentication | Backend |
| `COMMITWISE_DATA_DIR` | Data storage directory | Backend |
| `COMMITWISE_ACCOUNT_KEY` | Stable account fingerprint key | Backend |
| `COMMITWISE_ALLOWED_ORIGINS` | Allowed frontend origins for CORS | Backend |
| `PORT` | Hosting platform-provided server port | Backend runtime |

**Security Notice:**

- Never expose `GEMINI_API_KEY` in frontend code.
- Never use `NEXT_PUBLIC_` for backend secrets.
- Never commit `.env` files containing actual credentials.
- Keep the Admin Key in the backend environment.

---

# ☁️ Deployment

CommitWise uses:

## Frontend — Vercel

The Next.js frontend is deployed through Vercel.

Production website:

https://fophackathon.vercel.app/

Frontend environment variable:

```env
NEXT_PUBLIC_API_BASE_URL=https://commitwise-backend.onrender.com/api
```

## Backend — Render

The Java Spring Boot backend is deployed through Render using Docker.

Backend URL:

https://commitwise-backend.onrender.com

Health endpoint:

https://commitwise-backend.onrender.com/api/health

The backend uses `COMMITWISE_ALLOWED_ORIGINS` to configure permitted frontend origins.

### Render Free-Tier Considerations

- The service may spin down after inactivity.
- The first request after inactivity may experience a cold start.
- The filesystem is ephemeral.
- Demo data may be recreated after redeployment or instance replacement.
- Simulator auto-initialization helps restore the default demonstration dataset when the required data is missing.

---

# ⚠️ Limitations

CommitWise is designed as a hackathon demonstration project.

The following limitations should be understood:

1. **No Real Bank Integration:** Real bank APIs are not integrated. Bank accounts and transactions are simulated.
2. **Simulated Financial Data:** The Admin Simulator provides predefined financial scenarios for demonstration.
3. **Gemini API Availability:** Income Detection and Commitment Detection depend on the availability of the configured Gemini model. During periods of high demand or temporary service overload, such as HTTP 503 UNAVAILABLE errors, detection requests may fail. Users may need to retry later.
4. **No Detection Results on Failed AI Requests:** When an AI request fails before successful processing, no new detection results are saved. Existing confirmed financial records remain separate from pending detections.
5. **AI Usage and Quotas:** Gemini API usage is subject to the applicable API limits and availability.
6. **Free-Tier Hosting:** Render Free may introduce cold starts and temporary service unavailability.
7. **Ephemeral Storage:** Render Free does not guarantee persistent local filesystem storage across instance replacements or redeployments.
8. **Demo Authentication:** The current authentication and authorization implementation is intended for demonstration purposes and should not be treated as production-grade banking security.

**Important:** A temporary Gemini service failure does not necessarily indicate an invalid API key. If Income Detection or Commitment Detection fails due to model availability, wait and retry later.

CommitWise should not be used to connect real bank accounts or store real sensitive financial information.

---

# 🎯 Our Goal

CommitWise aims to transform personal finance management from passive expense tracking into proactive financial decision-making.

By combining AI-assisted financial analysis with a deterministic Java-based Safe to Spend Engine, CommitWise helps users:

- Understand their actual spending capacity.
- Anticipate upcoming financial commitments.
- Identify recurring income sources.
- Evaluate planned purchases.
- Avoid potential cash-flow shortages.
- Make smarter financial decisions.

**CommitWise — Spend Smarter. Stay Ahead.**
