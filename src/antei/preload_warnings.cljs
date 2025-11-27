(ns antei.preload-warnings
  (:require [app.utils :as utils]))

(when (exists? js/process)
  (aset (.-env js/process) "MUI_SUPPRESS_DEPRECATION_WARNINGS" "true"))

(utils/suppress-warnings)
