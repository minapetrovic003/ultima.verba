(ns ultima-verba.server
  (:require [ring.adapter.jetty :as jetty]
            [reitit.ring :as ring]
            [cheshire.core :as json]
            [ultima-verba.case-file :as case-file]
            [ultima-verba.room :as room]
            [ultima-verba.state :as state]
            [ultima-verba.game :as game]
            [ultima-verba.turn-timer :as timer]))

(defn handler [request]
  {:status  200
   :headers {"Content-Type" "text/plain"}
   :body    "Game server is running!!!"})

(defn json-response [data]
  {:status  200
   :headers {"Content-Type" "application/json"}
   :body    (json/generate-string data)})

(defn error-response [status message]
  {:status  status
   :headers {"Content-Type" "application/json"}
   :body    (json/generate-string {:error message})})

(defn read-body [request]
  (json/parse-string (slurp (:body request)) true))

(def tokens (atom {}))

(defn new-token! [name]
  (let [token (str (java.util.UUID/randomUUID))]
    (swap! tokens assoc token name)
    token))

(defn token-name [request]
  (get @tokens (get-in request [:headers "x-token"])))

(defn cases-handler [request]
  (json-response (case-file/get-case-titles)))

(defn rooms-handler [request]
  (json-response (state/waiting-rooms)))

(defn create-game-room [name case-id]
  (if (= case-id "ai")
    (state/create-ai-room! name)
    (state/create-room! name case-id)))

(defn create-room-handler [request]
  (let [body (read-body request)
        name (:name body)
        case-id (:case body)
        code (create-game-room name case-id)]
    (if code
      (let [current-room (state/get-room code)]
        (json-response
          {:code     code
           :token    (new-token! name)
           :fallback (boolean (:fallback current-room))}))
      (error-response 400 "Room can not be created"))))

(defn room-handler [request]
  (let [code (get-in request [:path-params :code])
        current-room (state/get-room code)
        name (token-name request)]
    (if current-room
      (json-response
        (assoc (room/get-room-info current-room)
          :is-host (and (some? name)
                        (= name (:host current-room)))))
      (error-response 404 "Room not found"))))

(defn join-room-handler [request]
  (let [code (get-in request [:path-params :code])
        body (read-body request)]
    (if (state/join-room! code (:name body))
      (json-response {:code  code
                      :name  (:name body)
                      :token (new-token! (:name body))})
      (error-response 400 "Could not join the room"))))

(defn leave-room-handler [request]
  (let [name (token-name request)
        code (state/room-of name)
        r (state/get-room code)
        token (get-in request [:headers "x-token"])]
    (if (and name
             (cond
               (= :waiting (:status r))
               (state/leave-room! name)
               (= :finished (:status r))
               (state/leave-finished-room! name)

               (timer/still-investigating? r)
               (timer/submit-move! code {:player name :leave true})

               :else
               (state/leave-game! name)))
      (do
        (swap! tokens dissoc token)
        (json-response {:left true}))
      (error-response 400 "Cannot leave now. Try again in few seconds."))))

(defn card-handler [request]
  (let [name (token-name request)
        current-room (state/get-room (state/room-of name))
        card (game/get-private-card current-room name)]
    (if card
      (json-response card)
      (error-response 403 "Wrong token"))))

(defn start-handler [request]
  (let [name (token-name request)
        code (state/room-of name)]
    (if (timer/start-game-with-timer! code name timer/turn-time)
      (json-response {:started true})
      (error-response 400 "Game can not be started"))))

(defn game-handler [request]
  (let [code (get-in request [:path-params :code])
        current-room (state/get-room code)]
    (if current-room
      (json-response (assoc (game/get-game-info current-room)
                       :time-left (timer/time-left code)
                       :clues (room/visible-clues current-room)))
      (error-response 404 "Room not found"))))

(defn turn-handler [request]
  (let [name (token-name request)
        code (state/room-of name)
        text (:text (read-body request))]
    (if (and (game/players-turn? (state/get-room code) name)
             (game/valid-text? text)
             (timer/send-room-move! code name text))
      (json-response {:sent true})
      (error-response 400 "You can not play now"))))

(defn investigate-handler [request]
  (let [name (token-name request)
        code (state/room-of name)
        action (:action (read-body request))
        clue (timer/investigate! code name action)]
    (if clue
      (json-response {:clue clue})
      (error-response 400 "Investigation failed"))))

(defn clue-texts [current-case]
  (into {} (map (fn [clue] [(:id clue) (:text clue)])
                (mapcat :clues (:roles current-case)))))

(defn case-handler [request]
  (let [code (get-in request [:path-params :code])
        current-room (state/get-room code)]
    (if current-room
      (json-response (assoc (room/get-public-case current-room)
                       :clue-texts (if (or (= (:phase current-room) :answers)
                                           (= (:phase current-room) :finished))
                                     (clue-texts (:case current-room))
                                     {})))
      (error-response 404 "Room not found"))))

(defn contradiction-handler [request]
  (let [name (token-name request)
        code (state/room-of name)
        body (read-body request)
        first-id (keyword (:first body))
        second-id (keyword (:second body))]
    (if (state/mark-contradiction! code name first-id second-id)
      (json-response {:marked true})
      (error-response 400 "Contradiction can not be marked"))))

(defn next-phase-handler [request]
  (let [name (token-name request)
        code (state/room-of name)]
    (if (state/next-phase! code name)
      (json-response {:phase (:phase (state/get-room code))})
      (error-response 400 "Phase can not be changed"))))

(defn read-answers [current-case answers]
  (into {}
        (map (fn [question]
               (let [id (:id question)
                     answer (get answers id)]
                 (if (keyword? (first (:options question)))
                   [id (keyword answer)]
                   [id answer])))
             (:questions current-case))))

(defn answers-handler [request]
  (let [name (token-name request)
        code (state/room-of name)
        current-room (state/get-room code)
        answers (read-answers (:case current-room) (read-body request))]
    (if (state/send-answers! code name answers)
      (json-response {:sent true})
      (error-response 400 "Answers can not be sent"))))

(defn results-handler [request]
  (let [code (get-in request [:path-params :code])
        results (state/get-results code)]
    (if results
      (json-response results)
      (error-response 400 "Game is not finished"))))

(def app
  (ring/ring-handler
    (ring/router
      [["/status" {:get handler}]
       ["/cases" {:get cases-handler}]
       ["/rooms" {:get  rooms-handler
                  :post create-room-handler}]
       ["/rooms/:code" {:get room-handler}]
       ["/rooms/:code/join" {:post join-room-handler}]
       ["/rooms/:code/game" {:get game-handler}]
       ["/rooms/:code/case" {:get case-handler}]
       ["/rooms/:code/results" {:get results-handler}]
       ["/card" {:get card-handler}]
       ["/leave" {:post leave-room-handler}]
       ["/start" {:post start-handler}]
       ["/turn" {:post turn-handler}]
       ["/investigate" {:post investigate-handler}]
       ["/contradiction" {:post contradiction-handler}]
       ["/next-phase" {:post next-phase-handler}]
       ["/answers" {:post answers-handler}]])
    (ring/routes
      (ring/create-resource-handler {:path "/"})
      (ring/create-default-handler))))


(defn start-server [port]
  (jetty/run-jetty app {:port port :join? false}))

(defn -main []
  (start-server 3000)
  (println "Server started -> http://localhost:3000"))