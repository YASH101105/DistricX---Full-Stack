# DistrictX contributor instructions

Start with docs/progress.md. Respect its milestone boundary and the owner's review checkpoints. Inspect the current tree and Git status before editing. Preserve working files. Add a feature package when it has executable responsibilities.

Use Java 25, the Maven parent BOM, PostgreSQL 17, and pinned frontend packages with a committed npm lockfile. Keep the default development stack small enough for an 8 GB Mac. Use append-only Flyway migrations. Never change released migration contents. Use DTOs at HTTP boundaries and enforce ownership in services. Keep secrets out of source and public responses.

PostgreSQL owns inventory and payment state. Future reservations must lock resources in deterministic order and validate owner, expiry and price in one transaction. DEMO tickets must carry a demo disclaimer. Partner integration requires authorization. Keep live payments disabled until explicitly approved.

Run the affected build, relevant tests and integration smoke check. Record exact results and limitations in docs/progress.md. Never push, deploy publicly, create paid resources or enable commercial payments without owner authorization.

## Cost requirement

Keep DistrictX free to build and use. Use free software and free APIs only. Core workflows must work locally without a paid account. Prefer seeded demo data, simulated payments and a local email sink. Before adding an optional external API or hosting provider, verify its current terms, quota and hard stop at the free limit. Where automatic charges are possible, use the local alternative. Apply this requirement to future milestones, including deployment.

## Visual direction

Use District by Zomato as the design reference for an Indian going-out guide. Carry its city-first navigation, category tabs, prominent photographic posters, concise venue and price details, and mobile browsing rhythm through future milestones. Keep DistrictX's own wordmark, editorial typography, original components and locally licensed imagery. Preserve the discovery design tokens and keyboard-accessible controls.

Use the supplied dark-app references for the theme across milestones: near-black page canvas, layered charcoal panels, warm-white text, violet selection states and colored category icons. Keep all booking totals and inventory labels connected to actual application data. Use screenshots as visual references only.
