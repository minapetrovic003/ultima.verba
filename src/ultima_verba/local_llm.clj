(ns ultima-verba.local-llm
  (:require [cheshire.core :as json]
            [clojure.java.io :as io])
  (:import [de.kherud.llama LlamaModel ModelParameters InferenceParameters]))

(defonce model (atom nil))

(defn model-path []
  (or (System/getenv "ULTIMA_MODEL")
      (str (io/file (System/getProperty "user.home")
                    ".cache/ultima-verba/qwen2.5-1.5b-instruct-q4_k_m.gguf"))))

(defn load-model []
  (let [params (doto (ModelParameters.)
                 (.setModel (model-path))
                 (.setCtxSize 4096)
                 (.setGpuLayers 0))]
    (LlamaModel. params)))

(defn get-model []
  (locking model
    (when (nil? @model)
      (reset! model (load-model)))
    @model))

(defn make-prompt [prompt]
  (str "<|im_start|>system\n"
       "Design English detective mysteries. Return JSON only."
       "<|im_end|>\n"
       "<|im_start|>user\n"
       prompt
       "<|im_end|>\n"
       "<|im_start|>assistant\n"))

(def ^:dynamic *temperature* 0.5)
(defn make-params [prompt schema limit]
  (let [grammar (LlamaModel/jsonSchemaToGrammar
                  (json/generate-string schema))]
    (doto (InferenceParameters. (make-prompt prompt))
      (.setTemperature (float *temperature*))
      (.setNPredict limit)
      (.setGrammar grammar))))

(defn complete [prompt schema limit]
  (locking model
    (let [llm (get-model)
          params (make-params prompt schema limit)]
      (.complete llm params))))

(defn close! []
  (locking model
    (when @model
      (.close @model)
      (reset! model nil))))

(defonce shutdown
         (.addShutdownHook (Runtime/getRuntime)
                           (Thread. ^Runnable close!)))