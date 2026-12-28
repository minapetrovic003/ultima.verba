(ns ultima-verba.bench
  (:require [criterium.core :refer [quick-bench]]
            [ultima-verba.case-file :as case-file]
            [ultima-verba.game :as game]))

(defn run-load-bench []
  (println "1. Load Blackwood case")
  (quick-bench (case-file/load-case "blackwood.edn")))

(defn run-game-bench []
  (let [mystery (case-file/load-case "blackwood.edn")
        answers (:solution mystery)
        room {:case mystery
              :players [{:name "Mina" :score 80}
                        {:name "Ana" :score 100}
                        {:name "Marko" :score 60}]}]

    (println "2. Validate case")
    (quick-bench (case-file/valid-case? mystery))

    (println "3. Assign roles to three players")
    (quick-bench (case-file/split-roles mystery 3))

    (println "4. Check one contradiction")
    (quick-bench (game/real-contradiction? room :s1 :s2))

    (println "5. Score correct answers")
    (quick-bench (game/answer-points mystery answers))

    (println "6. Rank three players")
    (quick-bench (vec (game/ranking room)))))

(defn -main [& _]
  (run-load-bench)
  (run-game-bench))