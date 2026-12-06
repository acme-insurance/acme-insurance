# 5. In-process fakes for stubbed applications

Status: accepted

## Context

The POC focuses on Claims, Pricing and CRM. Policy, Payments and Documents are needed by the flows (coverage lookup, paying the garage, storing photos) but are not built yet. The demo is meant to be extended to them later.

## Decision

Policy, Payments and Documents are in-process fake implementations inside the applications that need them, behind the same interface a real client would implement.

## Consequences

- No extra services to run; dev mode and tests stay simple.
- Swapping a fake for a real client (REST or Kafka) does not change application logic.
- Fakes must still honor the contract the flows rely on (for example, Payments ignores a duplicate payment request for the same claim).
- Cross-application behavior through these systems (latency, failures) is not exercised until the real applications exist.
