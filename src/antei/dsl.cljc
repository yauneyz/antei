(ns antei.dsl
  "Macros for the UI integration DSL.

  These macros keep test bodies declarative by automatically threading
  the world through actions and assertions while handling async results."
  #?(:cljs (:require [antei.sync]
                     [antei.stabilize])))

(defn- ensure-list
  "Ensure the form is a list so we can destructure the function call.

  Throws with a helpful error if not."
  [form kind]
  (when-not (and (seq? form) (seq form))
    (throw (ex-info (str kind " form must be a non-empty list")
                    {:form form})))
  form)

(defn- qualify
  "Qualify `sym` with `ns-name`."
  [ns-name sym]
  (if (namespace sym)
    sym
    (symbol ns-name (name sym))))

(defmacro action
  "Thread `world` (or promise of world) through an integration action.

  Usage: `(action world (click element))`.
  Expands to a promise that resolves with the updated world.
  Automatically qualifies the action symbol with `antei.actions`.

  The action is wrapped with event tracking that monitors all re-frame
  dispatches and waits for them to complete before moving to stabilization.

  After all events complete, automatically stabilizes the world to ensure:
  - Re-frame subscriptions have propagated
  - Components have re-rendered with new state
  - DOM queries will see updated elements"
  [world-expr call]
  (let [call (ensure-list call "Action")
        fn-sym (first call)
        args (rest call)
        qualified (qualify "antei.actions" fn-sym)]
    `(antei.dsl/chain ~world-expr
                      (fn [world#]
                        (-> (antei.sync/with-event-tracking
                             (fn [] (~qualified world# ~@args)))
                            (antei.dsl/chain antei.stabilize/stabilize!))))))


(defmacro check
  "Thread `world` through an assertion (sync or async automatically handled).

  Usage: `(check world (present? element))` or `(check world (modal-open? :map))`.
  Returns a promise resolving with the (unchanged) world.
  Assertion symbol is automatically qualified with `antei.assertions`.

  Now handles both sync and async assertions automatically - no need for check-async.
  The assertion function may return world directly (sync) or a promise of world (async)."
  [world-expr call]
  (let [call (ensure-list call "Assertion")
        fn-sym (first call)
        args (rest call)
        qualified (qualify "antei.assertions" fn-sym)]
    `(antei.dsl/chain ~world-expr
                      (fn [world#]
                        (~qualified world# ~@args)))))


(defmacro tap
  "Run `body` with the resolved world for side-effects/logging.

  Keeps world threading intact (returns a promise of the original world).
  Useful for inline assertions that don't live in `antei.assertions`."
  [world-expr & body]
  `(antei.dsl/tap* ~world-expr
                   (fn [world#]
                     (let [~'world world#]
                       ~@body))))

(defmacro ->world
  "Start a world pipeline that always works with promises.

  Example:
    (->world world
      (action (click button))
      (check (present? dialog)))

  Equivalent to `(-> (antei.dsl/realize world) ...)`."
  [world-expr & steps]
  (let [initial `(antei.dsl/realize ~world-expr)]
    (reduce (fn [acc step]
              (if (seq? step)
                (let [op (first step)
                      args (rest step)]
                  `(~op ~acc ~@args))
                (throw (ex-info "->world expects forms" {:step step}))))
            initial
            steps)))
