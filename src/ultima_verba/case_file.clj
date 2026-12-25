(ns ultima-verba.case-file
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]))

(def required-keys [:id :title :description :public-info :roles
                    :claims :contradictions :questions :solution
                    :explanation])

(defn load-case [file-name]
  (let [file (io/resource (str "cases/" file-name))]
    (if file
      (edn/read-string (slurp file))
      nil)))

(defn has-all-keys? [detective-case]
  (every? #(contains? detective-case %) required-keys))

(defn find-claim [detective-case claim-id]
  (first (filter #(= (:id %) claim-id) (:claims detective-case))))

(defn all-clues [detective-case]
  (mapcat :clues (:roles detective-case)))

(defn find-clue [detective-case clue-id]
  (first (filter #(= (:id %) clue-id) (all-clues detective-case))))

(defn contradictions-valid? [detective-case]
  (every? (fn [[first-id second-id]]
            (and (find-claim detective-case first-id)
                 (find-claim detective-case second-id)))
          (:contradictions detective-case)))

(defn solution-valid? [detective-case]
  (every? (fn [question]
            (some #(= % (get (:solution detective-case) (:id question)))
                  (:options question)))
          (:questions detective-case)))

(defn valid-case? [detective-case]
  (and (map? detective-case)
       (has-all-keys? detective-case)
       (contradictions-valid? detective-case)
       (solution-valid? detective-case)))

(defn unique-ids? [items]
  (let [ids (map :id items)]
    (and (every? some? ids)
         (= (count ids) (count (distinct ids))))))

(defn valid-role? [role]
  (and (string? (:name role))
       (vector? (:clues role))
       (not (empty? (:clues role)))
       (every? #(string? (:text %)) (:clues role))))

(defn valid-question? [question]
  (let [options (:options question)
        points (:points question)]
    (and (string? (:text question))
         (vector? options)
         (>= (count (distinct options)) 2)
         (integer? points)
         (pos? points))))

(defn valid-claim? [claim]
  (and (string? (:person claim))
       (string? (:text claim))))

(defn valid-ai-case? [detective-case]
  (let [roles (:roles detective-case)
        claims (:claims detective-case)
        questions (:questions detective-case)
        contradictions (:contradictions detective-case)]
    (and (map? detective-case)
         (vector? roles)
         (vector? claims)
         (vector? questions)
         (vector? contradictions)

         (not (empty? roles))
         (not (empty? claims))
         (not (empty? questions))
         (not (empty? contradictions))

         (every? valid-role? roles)
         (every? valid-claim? claims)
         (every? valid-question? questions)

         (unique-ids? claims)
         (unique-ids? questions)
         (unique-ids? (all-clues detective-case))

         (every? #(and (vector? %)
                       (= 2 (count %))
                       (apply not= %))
                 contradictions)

         (map? (:solution detective-case))
         (valid-case? detective-case))))

(defn public-case [detective-case]
  (select-keys detective-case [:id :title :description :public-info
                               :claims :questions]))

(defn role-names [detective-case]
  (map :name (:roles detective-case)))

(defn roles-for-player [roles player-index player-count]
  (->> (map-indexed vector roles)
       (filter (fn [[role-index _]]
                 (= (mod role-index player-count) player-index)))
       (map second)))

(defn split-roles [detective-case player-count]
  (vec (map (fn [player-index]
              (let [my-roles (roles-for-player (:roles detective-case)
                                               player-index
                                               player-count)]
                {:roles (vec (map :name my-roles))
                 :clues (vec (mapcat :clues my-roles))}))
            (range player-count))))

(defn max-points [detective-case]
  (reduce + 0 (map :points (:questions detective-case))))

(defn correct-answer? [detective-case question-id answer]
  (= (get (:solution detective-case) question-id) answer))

(def case-files {1 "necklace.edn"
                 2 "library.edn"
                 3 "letter.edn"
                 4 "blackwood.edn"})

(defn find-case [case-id]
  (let [file-name (get case-files case-id)]
    (if file-name
      (load-case file-name)
      nil)))

(defn get-case-titles []
  (let [case-ids (sort (keys case-files))]
    (map (fn [case-id]
           (:title (find-case case-id)))
         case-ids)))
