# Simulated integration

Simulated support is optional and available only on NeoForge. When Simulated is
installed and its runtime objects are available, the client can present a paired
docking connector through its owner block. If Simulated, its classes or a
runtime object is missing, the integration returns no presentation and unrelated
pings continue normally.

## Loading and failure boundary

The mod discovers and invokes the Simulated adapter lazily through reflection.
When Simulated is absent, ordinary loading does not resolve its optional classes
or members. A reflection failure, linkage failure or unsupported runtime shape
produces a handled-empty result. This result does not break unrelated capture,
validation or presentation.

## Paired docking connector

The supported connector case is `paired_docking_connector`. Resolution requires
the paired block's registry and block identity. The paired block's `FACING`
property must point to the adjacent owner position. The owner block there must
have the expected `docking_connector` block and block-entity identities and an
available block entity. The owner's own `FACING` property must point back toward
the paired block, so the two facing values are opposite. The owner's `POWERED`
property must also be true. The paired connector's owner is the
`docking_connector` block entity.

When all checks succeed, the adapter returns `PROXY_TO_OWNER` with the
`entity_block` target form. This adapter leaves a direct `docking_connector`
block unhandled so the ordinary owner path can handle it. A failed or unsupported
paired-connector check returns handled-empty. The adapter then invents no owner
and does not fall through as a different target.

## Candidate filtering

The default entity candidate blacklist includes `simulated:honey_glue`.
Filtering that entity ID does not load or validate a live Simulated runtime.
Coverage with a live Simulated session remains an integration gap, documented
in [verification](../testing/verification/integrations.md#simulated-integration-coverage).
