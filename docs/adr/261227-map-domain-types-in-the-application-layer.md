# Map domain types in the application layer, and close the domain to ports and adapters

## Status

Accepted, 2026-12-27

## Context

Each module of the app is hexagonal, with DDD building blocks ([shared contracts](../Collab%20app%20–%20shared%20contracts%20and%20conventions.md)). Until now the types of the domain crossed the ports:

- Use cases returned the errors of the domain, and REST adapters mapped those to problem-details codes.
- Repository ports took and returned aggregates, and database adapters mapped those to JPA entities with MapStruct.

jMolecules can check that only the application layer uses the domain, but its rule would have refused both. The `domain` packages therefore carried no label, and only our own `LayerRulesTests` checked them, with a table that allowed these uses. jMolecules skips packages without a label, so a missing label went unnoticed.

## Decision

We will map between the domain and the ports inside the application layer, and label every `domain` package `@Application`, so that jMolecules refuses domain types in ports and adapters.

- **Errors:** `port/in` has its own failure type per module, such as `AssetFailure`. The application layer maps the domain errors to it with an exhaustive `switch`.
- **Storage:** `port/out` has a record of plain values per aggregate, such as `AssetRecord`. The repository interface stays in the domain, and a class in the application layer implements it on top of the storage port.
- **Mappers in the application layer are written by hand.** The core must not depend on MapStruct. Adapters may still use it, between a stored record and its entity.

A type that only carries values to or from a port, without rules of its own, belongs to that port and not to the domain. This occurs mostly in `worker`.

The modules changed one at a time: `assets`, `auth`, `messaging`, `canvas` and `worker`.

## Consequences

**Positive**
- The domain can change without touching ports or adapters, as long as the mapping still works.
- The build enforces the boundary twice: jMolecules by label, and `LayerRulesTests` by package name, which also catches a missing label.
- Services still work with aggregates, because the repository interfaces did not change.

**Negative**
- There is a third form of every stored aggregate: aggregate, record and entity. A new field goes into all three.
- A handwritten mapper compiles when two fields of the same type are swapped. Every mapper therefore needs a test in which all values differ.
- Ids cross the ports as plain `UUID`s, so the compiler no longer notices a user id in the place of a workspace id.

**Revisit if**
- the failure types and records turn out to be plain copies that only ever change together with the domain, and keeping them in step costs more than the separation gains.

## Alternatives considered

### Keep domain types in the ports
Fewer types and mappers, and the errors are mapped only once. Adapters would stay tied to the domain model, and jMolecules could not check it.

### Move the repository interfaces to `port/out`
This makes every outgoing port look the same. But a repository speaks in aggregates, which is domain language, and every service would have to map records itself.

### MapStruct in the application layer
It generates the mapping and refuses fields without a counterpart. But the core would depend on a mapping framework, which is what the layers are meant to prevent.
