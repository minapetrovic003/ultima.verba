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

(defn create-room-handler [request]
  (let [body (read-body request)
        code (state/create-room! (:name body) (:case body))]
    (if code
      (json-response {:code  code
                      :token (new-token! (:name body))})
      (error-response 400 "Room can not be created"))))

(defn room-handler [request]
  (let [code (get-in request [:path-params :code])
        current-room (state/get-room code)]
    (if current-room
      (json-response (room/get-room-info current-room))
      (error-response 404 "Room not found"))))

(defn join-room-handler [request]
  (let [code (get-in request [:path-params :code])
        body (read-body request)]
    (if (state/join-room! code (:name body))
      (json-response {:code  code
                      :name  (:name body)
                      :token (new-token! (:name body))})
      (error-response 400 "Could not join the room"))))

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
        clue (state/investigate! code name action)]
    (if clue
      (do
        (timer/send-room-move! code name "")
        (json-response {:clue clue}))
      (error-response 400 "Investigation failed"))))

(def app
  (ring/ring-handler
    (ring/router
      [["/" {:get handler}]
       ["/cases" {:get cases-handler}]
       ["/rooms" {:get  rooms-handler
                  :post create-room-handler}]
       ["/rooms/:code" {:get room-handler}]
       ["/rooms/:code/join" {:post join-room-handler}]
       ["/rooms/:code/game" {:get game-handler}]
       ["/card" {:get card-handler}]
       ["/start" {:post start-handler}]
       ["/turn" {:post turn-handler}]
       ["/turn" {:post turn-handler}]
       ["/investigate" {:post investigate-handler}]])
    (ring/create-default-handler)))

(defn start-server [port]
  (jetty/run-jetty app {:port port :join? false}))

(defn -main []
  (start-server 3000)
  (println "Server started -> http://localhost:3000"))