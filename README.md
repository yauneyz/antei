# UI Integration Testing Framework

A ClojureScript integration testing framework for UI components using React Testing Library (RTL) and re-frame.

## Architecture

This framework is built around a "world" map that threads through all test operations, containing:
- RTL utilities (render result, queries, container, module refs)
- Re-frame state (app-db atom)
- Event log (for debugging)
- Cleanup functions
- Pretty DOM printer
- Default timeout configuration for async operations

### Async-First Design

The framework is **natively async-aware** to handle re-frame subscription lag:
- **Actions auto-stabilize**: After user interactions, automatic flushes + small delays ensure subscriptions propagate
- **Async assertions**: `will-*` functions wait with retry for conditions to be met
- **Async queries**: `wait-for-*` and `find-by-*` functions automatically retry until elements appear
- **No manual waiting**: The machinery handles timing - test code stays clean and declarative

## Directory Structure

```
test/integration/
├── fixtures/          # EDN app-db fixtures
│   └── happy-path.edn # Basic working state
├── cases/             # Actual test files
│   └── map_modal_test.cljs
├── driver.cljs        # World creation & management
├── async.cljs         # Async primitives (NEW - wait-for-condition, etc.)
├── dsl.cljs           # Runtime helpers for DSL threading
├── dsl.clj            # DSL macros (action/check/check-async/tap/->world)
├── queries.cljs       # RTL query wrappers (sync + async, a11y-first)
├── actions.cljs       # User interactions (auto-stabilizing)
├── assertions.cljs    # Test assertions (sync + async will-* pattern)
├── rf_interceptor.cljs # Event logging
├── events.cljs        # Test-specific events
└── macros.clj         # deftest-ui macro
```

## Running Tests

```bash
# Run all integration tests once
npm run test:int

# Watch mode (re-run on file changes)
npm run test:int:watch
```

## Writing Tests

### Basic Test Pattern

```clojure
(ns integration.cases.my-test
  (:require [integration.macros :refer-macros [deftest-ui-async]]
            [integration.queries :as q]
            [integration.actions :as act]
            [integration.assertions :as ia]
            [app.components.Frame])
  (:require-macros [integration.dsl :refer [->world action check check-async]]))

(deftest-ui-async my-test-name
  {:db-path "happy-path.edn"           ;; Load fixture
   :root app.components.Frame/Frame}   ;; Component to render

  (->world world
    ;; Action automatically stabilizes - no manual wait needed!
    (action (act/click (q/button-by-text world "Click Me")))

    ;; Async assertion waits for dialog to appear with retry
    (check-async (ia/will-be-present?
                  (fn [w] (q/query-by-role w :dialog))
                  "Dialog should appear"))))
```

### The World Map

The `world` binding is automatically provided in `deftest-ui` tests:

```clojure
{:root Frame                    ; Component being tested
 :container <DOM node>          ; RTL container element
 :render <RTL render result>    ; Full return value from rtl/render
 :queries <RTL render result>   ; Container-scoped query helpers
 :rtl <RTL module>              ; Module reference (waitFor, prettyDOM, ...)
 :screen <RTL screen>           ; Global screen helper (last render)
 :within <fn>                   ; within helper from RTL
 :app-db <atom>                 ; re-frame.db/app-db
 :log <atom>                    ; Step log
 :events <atom>                 ; Captured events
 :user <userEvent>              ; user-event instance for realistic input
 :cleanup <fn>                  ; Cleanup function
 :pretty-dom <fn>}              ; Pretty print DOM
```

### Query Functions (a11y-first)

The framework provides three types of queries:

#### Synchronous Queries (Immediate)
Use when elements are already in the DOM:
```clojure
;; Throw if not found
(q/by-role world :button {:name "Submit"})
(q/by-text world "Hello World")
(q/by-label world "Username")

;; Return nil if not found
(q/query-by-role world :button)
(q/query-by-text world "Hello")
```

#### RTL Async Queries (Built-in Retry)
Use RTL's native `findBy*` with 3s timeout for re-frame lag:
```clojure
(q/find-by-role world :dialog)  ; Returns promise, auto-retries
(q/find-by-text world "Loading...")
```

#### Re-frame-Aware Async Queries (Custom Retry)
Use for complex conditions after re-frame events:
```clojure
(q/wait-for-role world :button {:name "Dynamic Button"})
(q/wait-for-dialog world)
(q/wait-for-visible world (fn [w] (q/query-by-text w "Text")))
```

#### Fallback - CSS Selectors
```clojure
(q/by-selector world ".my-class")  ; Sync
(q/find-by-selector world ".modal")  ; Async with retry
```

### DSL Helpers

Integration tests use declarative DSL macros that handle async threading automatically:

#### Core Macros
```clojure
(->world world
  ;; Action - auto-qualifies to integration.actions/click
  ;; Automatically stabilizes after completion (no manual wait needed!)
  (action (click element))

  ;; Assertion - auto-qualifies to integration.assertions/*
  ;; NOW UNIFIED: All assertions are async-aware with retry by default
  ;; Fast-path: if condition already true, returns immediately
  (check (present? (fn [w] (q/query-by-role w :button))))
  (check (modal-open? :map))

  ;; Side-effect with world access (debugging, custom assertions)
  (tap (fn [w]
         (js/console.log "App DB" @(:app-db w))
         w)))
```

#### Actions Auto-Stabilize
Every action automatically:
1. Executes the user-event interaction
2. Flushes Reagent to process updates
3. Waits 10ms for re-frame subscription propagation
4. Flushes Reagent again to render with fresh subscriptions

#### Under the Hood
All actions return `js/Promise` that resolve to the updated world.
You can call functions directly if needed:

```clojure
(-> (act/click world element)         ; => promise of world
    (.then #(act/type-text % element "txt")))
```

### Assertion Functions

The framework provides a **unified async-aware assertion API**:

#### All Assertions Now Async-Aware
All assertions retry by default with fast-path optimization. No need to choose between sync/async:

```clojure
(->world world
  ;; All these retry automatically but resolve instantly if condition already true
  (check (present? (fn [w] (q/query-by-role w :button)) "Should be visible"))
  (check (has-text? (fn [w] (q/query-by-text w "Hello")) "Hello"))
  (check (modal-open? :map))  ; Waits for modal in app-db
  (check (app-db-has? [:ui :loading] false)))
```

#### How It Works
- **Fast-path**: If condition is already true, returns immediately (no waiting)
- **Retry**: If condition is false, retries every 50ms up to 3000ms timeout
- **Flexible**: Pass element directly for immediate check, or query function for async retry

```clojure
(->world world
  ;; Click triggers re-frame event
  (action (click button))

  ;; These all retry automatically - no check-async needed!
  (check (modal-open? :map))                    ; Waits for app-db update
  (check (present? (fn [w] (q/query-dialog w))  ; Waits for DOM
                   "Dialog should appear"))
  (check (has-text? (fn [w] (q/query-by-text w "Success"))
                    "Success")))                 ; Waits for text
```

All assertions throw `ex-info` with rich context on failure (log, events, DOM, app-db).

### Creating Fixtures

Create EDN files in `test/integration/fixtures/`:

```clojure
;; my-fixture.edn
{:dsl {:documents {...}
       :groups {...}}
 :ui {:active-group :workspace-1}
 :modals {}
 :settings {...}}
```

Then reference in your test:

```clojure
(deftest-ui my-test
  {:db-path "my-fixture.edn"}
  ...)
```

## Best Practices

1. **Use a11y queries first**: `by-role`, `by-label`, `by-text` over CSS selectors
2. **Thread the world**: All functions take and return world - use `->world` macro
3. **Choose the right query**:
   - Already rendered? Use sync (`by-*`, `query-by-*`)
   - Appears after event? Use async (`wait-for-*`, `find-by-*`)
4. **Choose the right assertion**:
   - Check immediate state? Use sync (`present?`, `has-text?`, `modal-open?`)
   - Wait for state change? Use async (`will-be-present?`, `modal-will-open?`)
5. **No manual waits**: Actions auto-stabilize, async assertions auto-retry
6. **Check the log**: On failure, inspect `:log`, `:events`, `:dom` in error data
7. **Keep tests focused**: One behavior per test
8. **Use fixtures**: Create reusable EDN states

## Unified Async API - How It Works

### Everything Retries by Default (with Fast-Path)

All queries and assertions now use the unified async API with fast-path optimization:

| What | How It Works | Example |
|------|--------------|---------|
| Queries | Retry automatically, instant if exists | `(q/by-role world :button)` returns promise |
| Assertions | Retry automatically, instant if true | `(check (modal-open? :map))` waits if needed |
| Fast-path | Checks immediately first, only retries if needed | 0ms if condition true, up to 3000ms if retrying |

### Common Patterns

```clojure
;; Pattern: Click button, wait for modal - UNIFIED API
(->world world
  (tap (fn [w]
         (-> (q/by-role w :button {:name "Open"})
             (.then (fn [btn] (act/click w btn))))))
  (check (modal-open? :map))                      ; Retries automatically
  (check (present? (fn [w] (q/query-dialog w))))) ; Retries automatically

;; Pattern: Type text, wait for search results - UNIFIED API
(->world world
  (tap (fn [w]
         (-> (q/by-role w :textbox)
             (.then (fn [input] (act/type-text w input "search"))))))
  (check (present? (fn [w] (q/query-by-text w "Result 1")))))

;; Pattern: Complex condition with custom wait
(->world world
  (action (click button))
  (tap (fn [w]
         ;; Use async primitives directly for custom conditions
         (async/wait-for-condition
          w
          (fn [world]
            (let [db @(:app-db world)]
              (> (count (:items db)) 5)))))))
```

## Example: Full Test (Unified Async API)

```clojure
(deftest-ui-async map-modal-opens-from-control-nav
  {:db-path "happy-path.edn"
   :root app.components.Auth/App}

  (->world world
    ;; Find button and click (async query with fast-path)
    (tap (fn [w]
           (-> (q/by-role w :button {:name "Workspaces"})
               (.then (fn [button] (act/click w button))))))

    ;; Wait for modal in app-db (async assertion with fast-path)
    (check (modal-open? :map))

    ;; Wait for modal in DOM (async assertion with fast-path)
    (check (present? (fn [w] (q/query-by-role w :dialog))
                     "Map modal dialog should be visible"))

    ;; Verify event was dispatched
    (tap (fn [w]
           (is (rf-log/event-dispatched? :map/launch-group))
           w))))
```

**Key features of unified API:**
- ✅ Single `check` macro handles both sync and async
- ✅ All queries retry automatically with fast-path optimization
- ✅ All assertions retry automatically with fast-path optimization
- ✅ Actions auto-stabilize with proper re-frame timing
- ✅ Test code is declarative and self-documenting

## Debugging

When a test fails, the error includes:

- **Log**: All actions/assertions performed
- **Events**: All re-frame events dispatched
- **DOM**: Pretty-printed DOM state
- **App-DB**: Current re-frame app-db state

## Dependencies

- `@testing-library/react` - DOM testing
- `@testing-library/user-event` - Realistic interactions
- `jsdom` - DOM environment for Node
- `day8.re-frame.test` - re-frame test utilities
- `applied-science/js-interop` - Better JS interop
