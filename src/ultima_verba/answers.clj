(ns ultima-verba.answers
  (:require [ultima-verba.case-file :as case-file]))

(def blackwood-case
  (delay (case-file/load-case "blackwood.edn")))

(defn make-answer-boxes [player-names]
  (into {} (map (fn [name] [name (promise)]) player-names)))

(defn valid-answers?
  ([answers]
   (valid-answers? @blackwood-case answers))
  ([detective-case answers]
   (every? (fn [question]
             (some #(= % (get answers (:id question)))
                   (:options question)))
           (:questions detective-case))))

(defn submit-answers!
  ([boxes name answers]
   (submit-answers! @blackwood-case boxes name answers))
  ([detective-case boxes name answers]
   (let [box (get boxes name)]
     (if (and box
              (not (realized? box))
              (valid-answers? detective-case answers))
       (do
         (deliver box answers)
         true)
       false))))

(defn submitted-players [boxes]
  (map first (filter (fn [[_ box]] (realized? box)) boxes)))

(defn waiting-for [boxes]
  (map first (remove (fn [[_ box]] (realized? box)) boxes)))

(defn all-submitted? [boxes]
  (every? realized? (vals boxes)))

(defn collect-answers [boxes]
  (future
    (into {} (map (fn [[name box]] [name @box]) boxes))))

(defn count-correct [answers]
  (count (filter (fn [[question-id answer]]
                   (case-file/correct-answer? @blackwood-case question-id answer))
                 answers)))

(defn correct-counts [boxes]
  (future
    (into {} (map (fn [[name answers]] [name (count-correct answers)])
                  @(collect-answers boxes)))))
