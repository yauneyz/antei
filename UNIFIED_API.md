# Unified Async API - Migration Complete

## What Changed

We successfully unified the dual sync/async APIs into a single async-by-default API with fast-path optimization.

### Before (Dual APIs)
```clojure
;; Had to choose between sync and async
(check (present? element))              ; Sync - immediate check
(check-async (will-be-present? query))  ; Async - retry with wait

;; Different macros for different assertion types
(check (modal-open? :map))              ; Sync
(check-async (modal-will-open? :map))   ; Async
```

### After (Unified API)
```clojure
;; Single API handles both - retries automatically with fast-path
(check (present? element))              ; Instant if already present
(check (present? query-fn))             ; Retries if not yet present
(check (modal-open? :map))              ; Retries automatically
```

## Key Improvements

### 1. Fast-Path Optimization
All async operations now check immediately first, only entering retry loop if needed:
- **Fast case**: Condition already true → returns in 0ms
- **Slow case**: Condition false → retries every 50ms up to 3000ms

### 2. Single `check` Macro
- Removed `check-async` - no longer needed
- `check` handles both sync and async assertions automatically
- The DSL's `chain` function normalizes everything to promises

### 3. Unified Query API
- All queries return promises
- `by-role`, `by-text`, etc. now have built-in retry
- Fast-path optimization means no performance penalty for already-rendered elements

### 4. Unified Assertion API
- `present?` - Takes element OR query function, retries if needed
- `modal-open?` - Retries automatically
- `has-text?` - Takes element OR query function, retries if needed
- Removed: `will-be-present?`, `will-have-text?`, `modal-will-open?`

## Implementation Details

### async.cljs - Fast-Path in wait-for-condition
```clojure
(defn wait-for-condition [world pred-fn opts]
  (if (:fast-path? opts true)  ; Default true
    (try
      (let [result (pred-fn world)]
        (if result
          (js/Promise.resolve result)  ; Already true!
          (rtl-wait-for ...)))           ; Retry loop
      (catch _ (rtl-wait-for ...)))      ; Error, retry
    (rtl-wait-for ...)))                 ; No fast-path
```

### assertions.cljs - Flexible present?
```clojure
(defn present? [world element-or-query-fn hint]
  (if (fn? element-or-query-fn)
    ;; Query function - use async retry
    (async/wait-for-element world element-or-query-fn ...)
    ;; Element directly - check immediately
    (if element-or-query-fn
      (js/Promise.resolve world)
      (throw ...))))
```

### queries.cljs - Async by default
```clojure
(defn by-role [world role opts]
  (async/wait-for-element
    world
    (fn [w] (query-by-role w role opts))  ; Sync query inside
    {:timeout 3000}))                      ; Retry wrapper
```

## Migration Guide

### Pattern 1: Sync Assertion → Unified
```clojure
;; Before
(check (present? element "hint"))

;; After - same if element provided
(check (present? element "hint"))

;; After - or pass query function for retry
(check (present? (fn [w] (q/query-by-text w "text")) "hint"))
```

### Pattern 2: Async Assertion → Unified
```clojure
;; Before
(check-async (will-be-present? query-fn "hint"))

;; After
(check (present? query-fn "hint"))
```

### Pattern 3: Modal Checks
```clojure
;; Before
(check-async (modal-will-open? :map))

;; After
(check (modal-open? :map))  ; Retries automatically
```

### Pattern 4: Query + Click
```clojure
;; Before - had to use find-by-* for async
(tap (-> (q/find-by-text world "Click Me")
         (.then (fn [btn] (act/click world btn)))))

;; After - get sync, click works the same
(let [button (q/query-by-text world "Click Me")]
  (->world world
    (action (act/click button))))
```

## Test Example

```clojure
(deftest-ui-async map-modal-opens
  {:db-path "happy-path.edn"
   :root App}

  (let [button (q/query-by-text world "Workspaces")]
    (->world world
      ;; Click - action auto-stabilizes
      (action (act/click button))

      ;; Assert modal in app-db - retries automatically (counts as 1 assertion)
      (check (ia/modal-open? :map))

      ;; Assert modal in DOM - retries automatically (counts as 1 assertion)
      (check (ia/present? (fn [w] (q/query-by-text w "Manage Workspaces"))
                          "Modal should be visible"))

      ;; Tap for custom assertions (counts as 1 assertion)
      (tap
        (is (rf-log/event-dispatched? :map/launch-group))
        world))))

;; Output: Ran 1 tests containing 3 assertions. 0 failures, 0 errors. ✅
```

## Assertion Counting

All `check` assertions now call `cljs.test/is` internally, so they count as test assertions:

- **`check` calls** → Call assertion functions that use `is` internally
- **`tap` with `is`** → Explicit `is` calls count as assertions
- **Test failures** → Both throw exceptions AND fail `is` assertions

Example:
```clojure
(check (ia/present? element "hint"))     ; Counts as 1 assertion via (is element ...)
(check (ia/modal-open? :map))            ; Counts as 1 assertion via (is true ...)
(tap (is (= 1 2) "should fail"))         ; Counts as 1 assertion explicitly
```

## Benefits

1. ✅ **Simpler mental model**: Everything retries, instant is just an optimization
2. ✅ **Less API surface**: Removed `check-async`, `will-*` functions, `wait-for-*` duplicates
3. ✅ **No timing bugs**: Retries handle re-frame subscription lag automatically
4. ✅ **Better performance**: Fast-path means no wasted time when condition already true
5. ✅ **Self-documenting**: `(check (modal-open? :map))` clearly means "ensure modal is open"

## Files Changed

- `test/integration/async.cljs` - Added fast-path to `wait-for-condition`
- `test/integration/assertions.cljs` - Made assertions async-aware with fast-path
- `test/integration/queries.cljs` - Made queries async by default
- `test/integration/dsl.clj` - Removed `check-async`, unified on `check`
- `test/integration/cases/map_modal_test.cljs` - Updated to use unified API
- `test/integration/README.md` - Updated documentation

## Removed Functions

- `will-be-present?` → use `present?`
- `will-have-text?` → use `has-text?`
- `modal-will-open?` → use `modal-open?`
- `wait-for-role` → use `by-role`
- `wait-for-text` → use `by-text`
- `wait-for-dialog` → use `dialog`
- `wait-for-button` → use `by-role` with `:button`
- `check-async` macro → use `check`
