(ns ultima-verba.flow-test
  (:require [midje.sweet :refer [fact =>]]
            [ultima-verba.state :as state]
            [ultima-verba.room :as room]
            [ultima-verba.game :as game]))


(def correct-answers
  {:culprit "Clara Finch"
   :time "22:30"
   :location "Library"
   :key-clue :g1
   :false-statement :s1})


(def wrong-answers
  {:culprit "Thomas Reed"
   :time "22:15"
   :location "Library"
   :key-clue :w1
   :false-statement :s5})


(defn blackwood-game []
  (state/reset-state!)
  (let [host "Alex"
        second-player "Ana"
        case-id 4
        code (state/create-room! host case-id)]
    (state/join-room! code second-player)
    (state/start-game! code host)
    code))


(defn end-investigation [code]
  (state/skip-turn! code)
  (state/skip-turn! code)
  (state/skip-turn! code)
  (state/skip-turn! code)
  (state/skip-turn! code)
  (state/skip-turn! code))


(fact "Blackwood case rome (create)"
      (let [new-room (room/create-room "ABC123" 4)
            current-case (:case new-room)
            title (:title current-case)
            clues (:clues current-case)
            number-of-clues (count clues)]
        title => "Midnight at Blackwood Manor"
        number-of-clues => 10))


(fact "Player get clues"
      (let [code (blackwood-game)
            current-room (state/get-room code)
            alex-card (game/get-private-card current-room "Alex")
            ana-card (game/get-private-card current-room "Ana")
            alex-clues (:clues alex-card)
            ana-clues (:clues ana-card)
            alex-count (count alex-clues)
            ana-count (count ana-clues)]
        alex-count => 6
        ana-count => 4))


(fact "Players dont see solution"
      (let [code (blackwood-game)
            current-room (state/get-room code)
            public-case (room/get-public-case current-room)
            claims (:claims public-case)
            number-of-claims (count claims)
            has-solution (contains? public-case :solution)]
        number-of-claims => 8
        has-solution => false))


(fact "Check true contradiction"
      (let [new-room (room/create-room "ABC123" 4)
            result (game/real-contradiction? new-room :s1 :s2)]
        result => true))


(fact "Check contradiction in reverse order"
      (let [new-room (room/create-room "ABC123" 4)
            result (game/real-contradiction? new-room :s2 :s1)]
        result => true))


(fact "Check false contradiction"
      (let [new-room (room/create-room "ABC123" 4)
            result (game/real-contradiction? new-room :s1 :s5)]
        result => false))


(fact "Check when player  mark contradiction"
      (let [code (blackwood-game)
            first-result (state/mark-contradiction!
                           code "Alex" :s1 :s2)]
        first-result => false

        (end-investigation code)

        (let [current-room (state/get-room code)
              phase (:phase current-room)]
          phase => :contradictions)

        (let [second-result (state/mark-contradiction!
                              code "Alex" :s1 :s2)]
          second-result => true)))


(fact "Check points for contradictions"
      (let [code (blackwood-game)]
        (end-investigation code)

        (state/mark-contradiction! code "Alex" :s1 :s2)
        (state/mark-contradiction! code "Ana" :s1 :s5)

        (let [current-room (state/get-room code)
              alex (game/find-player current-room "Alex")
              ana (game/find-player current-room "Ana")
              alex-score (:score alex)
              ana-score (:score ana)]
          alex-score => 10
          ana-score => -5)))


(fact "Player cannot mark same contradiction twice"
      (let [code (blackwood-game)]
        (end-investigation code)

        (let [result (state/mark-contradiction!
                       code "Alex" :s1 :s2)]
          result => true)

        (let [result (state/mark-contradiction!
                       code "Alex" :s2 :s1)]
          result => false)

        (let [result (state/mark-contradiction!
                       code "Alex" :s1 :s1)]
          result => false)

        (let [result (state/mark-contradiction!
                       code "Ana" :s1 :s2)]
          result => true)))


(fact "Only host change phase"
      (let [code (blackwood-game)]
        (end-investigation code)

        (let [result (state/next-phase! code "Ana")]
          result => false)

        (let [result (state/next-phase! code "Alex")]
          result => true)

        (let [current-room (state/get-room code)
              phase (:phase current-room)]
          phase => :answers)))


(fact "Play full game"
      (let [code (blackwood-game)]

        (end-investigation code)

        (state/mark-contradiction! code "Alex" :s1 :s2)
        (state/mark-contradiction! code "Ana" :s1 :s5)

        (state/next-phase! code "Alex")

        (let [result (state/send-answers!
                       code "Alex" correct-answers)]
          result => true)

        (let [result (state/send-answers!
                       code "Alex" wrong-answers)]
          result => false)

        (let [results (state/get-results code)]
          results => nil)

        (let [result (state/send-answers!
                       code "Ana" wrong-answers)]
          result => true)

        (let [current-room (state/get-room code)
              status (:status current-room)]
          status => :finished)

        (let [results (state/get-results code)
              ranking (:ranking results)
              first-player (first ranking)
              second-player (second ranking)]

          (count ranking) => 2

          (:name first-player) => "Alex"
          (:score first-player) => 100
          (:place first-player) => 1

          (:name second-player) => "Ana"
          (:score second-player) => 10
          (:place second-player) => 2

          (let [current-case (room/blackwood-case)
                correct-solution (:solution current-case)
                result-solution (:solution results)]
            result-solution => correct-solution)

          (let [contradictions (:found-contradictions results)
                number-of-contradictions (count contradictions)]
            number-of-contradictions => 1))))


(fact "Players can have same place"
      (let [alex {:name "Alex" :score 20}
            ana {:name "Ana" :score 10}
            mark {:name "Mark" :score 20}
            players [alex ana mark]
            current-room {:players players}
            ranking (game/ranking current-room)
            first-player (first ranking)
            second-player (second ranking)
            third-player (nth ranking 2)]

        (count ranking) => 3

        (:name first-player) => "Mark"
        (:score first-player) => 20
        (:place first-player) => 1

        (:name second-player) => "Alex"
        (:score second-player) => 20
        (:place second-player) => 1

        (:name third-player) => "Ana"
        (:score third-player) => 10
        (:place third-player) => 3))


(fact "Game without questions"
      (state/reset-state!)

      (let [host "Alex"
            second-player "Ana"
            case-id 1
            code (state/create-room! host case-id)]

        (state/join-room! code second-player)
        (state/start-game! code host)

        (end-investigation code)

        (let [result (state/next-phase! code host)]
          result => true)

        (let [current-room (state/get-room code)
              status (:status current-room)]
          status => :finished)

        (let [results (state/get-results code)
              ranking (:ranking results)
              names (map (fn [player]
                           (:name player))
                         ranking)]
          names => ["Ana" "Alex"])))


(fact "Roles for two players are sherd"
      (let [code (blackwood-game)
            current-room (state/get-room code)
            alex-card (game/get-private-card current-room "Alex")
            ana-card (game/get-private-card current-room "Ana")]
        (:role alex-card) => "The Witness, The Assistant, The Archivist"
        (:role ana-card) => "The Guard, The Investigator"))


(fact "1 role 1 clue, evry roles have clues"
      (let [code (blackwood-game)
            current-room (state/get-room code)
            alex-clues (:clues (game/get-private-card current-room "Alex"))
            ana-clues (:clues (game/get-private-card current-room "Ana"))
            green-dress "At 22:30 you saw someone in a green dress entering the library."]
        (first alex-clues) => "You saw the document on the library desk at 22:15."
        (first ana-clues) => green-dress
        (some #(= % green-dress) alex-clues) => nil))


(fact "With five players everyone has one role and two clues"
      (state/reset-state!)
      (let [code (state/create-room! "Alex" 4)]
        (state/join-room! code "Ana")
        (state/join-room! code "Mark")
        (state/join-room! code "Sara")
        (state/join-room! code "John")
        (state/start-game! code "Alex")
        (let [current-room (state/get-room code)
              john-card (game/get-private-card current-room "John")
              mark-card (game/get-private-card current-room "Mark")]
          (:role john-card) => "The Archivist"
          (count (:clues john-card)) => 2
          (:role mark-card) => "The Assistant"
          (first (:clues mark-card))
          => "Around 22:20 you heard Lord Blackwood arguing with a woman in the hallway about selling old papers.")))


(fact "Old cases still use the simple roles"
      (state/reset-state!)
      (let [code (state/create-room! "Alex" 1)]
        (state/join-room! code "Ana")
        (state/start-game! code "Alex")
        (:role (game/get-private-card (state/get-room code) "Ana")) => "The Guard"))

(fact "Host leaves during investigation"
      (let [code (blackwood-game)]
        (state/leave-game! "Alex") => true
        (:host (state/get-room code)) => "Ana"
        (game/current-player (state/get-room code)) => "Ana"
        (state/leave-game! "Ana") => true
        (state/get-room code) => nil))

(fact "Leaving does not block results"
      (let [code (blackwood-game)]
        (end-investigation code)
        (state/next-phase! code "Alex")
        (state/send-answers! code "Ana" correct-answers)
        (state/leave-game! "Alex") => true
        (:status (state/get-room code)) => :finished
        (map :name (:ranking (state/get-results code))) => ["Ana"]))

(fact "Players can return to the menu after a game"
      (let [code (blackwood-game)]

        (state/leave-finished-room! "Alex") => false

        (end-investigation code)
        (state/next-phase! code "Alex")

        (state/send-answers! code "Alex" correct-answers)
        (state/send-answers! code "Ana" wrong-answers)

        (let [results (state/get-results code)]

          (state/leave-finished-room! "Alex") => true

          (state/room-of "Alex") => nil

          (state/get-results code) => results

          (string? (state/create-room! "Alex" 4)) => true

          (state/leave-finished-room! "Ana") => true

          (state/get-room code) => nil))

      (state/reset-state!))