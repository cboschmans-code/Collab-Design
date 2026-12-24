# Use Vavr for domain validation and use case results

## Status

Accepted, 2026-12-23

## Context

The backend is one Spring Modulith application on Java 25 and Spring Boot 4. Each module is hexagonal, with DDD building blocks ([shared contracts](../Collab%20app%20–%20shared%20contracts%20and%20conventions.md)). This repository holds only design docs so far, and before this decision they said how failure works:

- Value objects are records that validate in the constructor, so invalid input can only surface as an exception, one problem at a time.
- Aggregates change state through business methods. Rule violations throw, for example `IllegalAssetTransition` in the [Assets module](../Collab%20app%20–%20Assets%20module.md).
- Application services implement the use cases and own the `@Transactional` boundary.
- The API returns RFC 9457 problem details with a `code`, such as `LAST_OWNER` or `QUOTA_EXCEEDED`. Many of these are expected business outcomes, but no method signature shows them.
- The `domain` layer may depend only on Java and `shared.domain`.

## Decision

We will use [Vavr](https://github.com/vavr-io/vavr) (`io.vavr:vavr`) in the domain and application layers of every module, so that a method returns either a valid result or a clearly defined error:

- **Domain objects** are created through a static factory, `validateThenCreate(...)`, that returns `Validation<E, T>`: the valid object, or the errors.
- **Use case handlers** (the application services behind `port/in`) return `Either<Error, Void>`: `Right` when the command succeeded, `Left` with the error when it did not.

```java
// domain
static Validation<Seq<ChannelError>, Channel> validateThenCreate(...)
// application
Either<ChannelError, Void> rename(RenameChannel command)
```

We do this because functional design emphasises immutability, explicit inputs and outputs, and predictable behaviour. Expected failures become part of the signature, and callers have to deal with them. The two types split the work: combining `Validation`s collects every error, while a chain of `Either`s stops at the first.

`Error` is a sealed interface hierarchy of records, one per module (`ChannelError` above), not `java.lang.Error`. Exceptions stay for bugs and infrastructure failures, such as a database outage or an optimistic lock conflict.

A `Left` marks the transaction for rollback. We use [transactional-either-spring-boot](https://github.com/emedina/transactional-either-spring-boot/tree/d468a6f8b04ca9a9f6d575dd206e826fa36afe1c) for this, because Spring's own `@Transactional` rolls back on unchecked exceptions and on a failed Vavr `Try`, but [not on an `Either`](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html). Handlers carry one shared annotation, `@UseCaseTransaction`, defined as the library's `@Transactional(rollbackForWithEither = Object.class)`.

**Assumption:** use cases that must hand something back return `Either<Error, T>`. `requestUpload`, for example, returns an asset id and upload URL, which `Void` cannot carry.

**Assumption:** module APIs in the root packages stay plain Java, as the layer rules require.

## Consequences

**Positive**
- A form with three bad fields can report all three in one 400 response.
- Each `Left` maps to one problem-details `code`. With sealed error types, the compiler checks that the mapping in `adapter.in` is complete.
- Domain and use case tests assert on returned values, with no Spring and no exception assertions.

**Negative**
- **The rollback library needs care.** We ran version 1.0.0 on Spring Boot 4.0.1, Java 25 and Vavr 1.1.0 with an H2 database:
  - Without a rollback rule, a `Left` still commits, although its README says otherwise.
  - A rule that names a sealed interface (`rollbackForWithEither = ChannelError.class`) throws a `NullPointerException` and leaves the transaction open, because the library checks superclasses only. `Object.class` matches every error.
  - Importing its `TransactionManagerConfigWithEither` stops Spring Boot from starting, because of a second `AnnotationTransactionAttributeSource` bean. We register the interceptor in our own configuration instead.
- Spring's `@Transactional` on a handler compiles and silently commits a `Left`. An ArchUnit rule has to forbid it.
- The library is small, and 1.1.0 already targets Java 27, so we stay on 1.0.0 while we are on Java 25.
- Module design docs that describe exceptions or `void` business methods, such as Assets, must be brought in line with the [shared contracts](../Collab%20app%20–%20shared%20contracts%20and%20conventions.md).
- A record's canonical constructor cannot be less accessible than the record, so a public value object can be created without `validateThenCreate`. The constructor keeps a guard that throws, since reaching it with invalid data is a bug.
- Vavr does not make aggregates immutable. `Asset`, for example, is designed to change in place (`void confirmUpload(...)`), so such methods still need to be reworked to return a result.
- `Validation.combine` takes [at most 8 values](https://www.baeldung.com/vavr-validation-api). Larger objects need nested value objects.
- Every module's core depends on a third-party library, and developers must learn `map`, `flatMap` and `fold`. Vavr's `Seq` and `List` should stay out of module APIs and JSON.

**Revisit if**
- Java gains a standard result type, or Vavr stops being maintained.
- The rollback library blocks a Spring Boot or Java upgrade. Its interceptor could then be replaced by a small one of our own.

## Alternatives considered

### Exceptions, as the design docs first described
No dependency, familiar to every Spring developer, and rollback works by default. Expected failures stay invisible in signatures, and validation stops at the first error.

### Own `Result` type with sealed interfaces and records
Small, dependency-free, keeps the current domain layer rule, and supports exhaustive `switch`, which Vavr 1.1.0's `Either` and `Validation` do not because they are not sealed. We would have to write, test and maintain the combinators and error accumulation that Vavr provides.

### Jakarta Bean Validation
Built into Spring and reports all violations at once. It suits request DTOs in `adapter.in.web`, but it checks an object after it has been constructed, so an invalid domain object can exist, and it does not cover use case outcomes.
