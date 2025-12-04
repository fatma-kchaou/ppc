import javax.swing.*;
import java.awt.*;
import java.io.*;//Necessaire pour  la communication, toutes les operations d’entree/sortie (Input/Output).
//BufferedReader → lire le texte envoye par un client
//InputStreamReader → convertir les bytes du socket en texte
//PrintWriter → envoyer des messages au client
//gerer les exceptions IOException    ///Lire/ecrire dans les sockets (texte)     
import java.net.*;// pour les operations reseau TCP . 
//Utilise pour :ServerSocket → ecoute les connexions/Socket → represente un client connecte
//recuperer l’adresse du client (getInetAddress())
// C’est le cœur du programme : sans java.net, impossible de faire un serveur TCP./////Sockets + reseau TCP
import java.util.Map;///Structure pour stocker les clients
import java.util.concurrent.ConcurrentHashMap;//Gestion securisee multi-threads

public class ServeurSimple {

    private static final int PORT = 5000;//port d'ecoute du serveur TCP
    private static final Map<PrintWriter, String> clients = new ConcurrentHashMap<>();//PrintWriter : pour envoyer des messages aux clients
    private static JTextArea logArea;

    public static void main(String[] args) {
       
        SwingUtilities.invokeLater(() -> {
            createAndShowGUI();
            log("Serveur demarre sur le port " + PORT);

            // Lancer le serveur dans un thread separe
            new Thread(() -> startServer()).start();//cree un nouveau thread pour le serveur, lance un nouveau thread pour accepter les clients.
        });
    }

    private static void startServer() {
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket clientSocket = serverSocket.accept();//Attend une connexion client (bloquant)
                //quand un client se connecte, on obtient un Socket pour communiquer avec lui
                log("Nouveau client connecte : " + clientSocket.getInetAddress());
                new Thread(new ClientHandler(clientSocket)).start();//Lance un nouveau thread pour gerer ce client
                //Chaque client est gere dans son propre thread pour permettre au serveur de continuer a accepter d'autres connexions.
                //Le thread ClientHandler s'occupe de la communication avec le client connecte.
                //Cela permet au serveur de gerer plusieurs clients simultanement sans blocage.
                //Le thread principal du serveur reste libre pour accepter de nouvelles connexions.
                // C'est le principe de base des serveurs multi-threades.
            }
        } catch (IOException e) {
            log("erreur serveur : " + e.getMessage());
        }
    }

    // Cree la fenêtre graphique
    private static void createAndShowGUI() {
        JFrame frame = new JFrame("Serveur - Historique des clients");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(700, 500);

        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setFont(new Font("Monospaced", Font.PLAIN, 14));
        logArea.setBackground(new Color(245, 245, 245));

        JScrollPane scrollPane = new JScrollPane(logArea);  
        frame.add(scrollPane, BorderLayout.CENTER); 

        frame.setVisible(true);
    }

    private static void log(String message) {
        System.out.println(message);
        if (logArea != null) {
            SwingUtilities.invokeLater(() -> {
                logArea.append(message + "\n");
                logArea.setCaretPosition(logArea.getDocument().getLength());
            });
        }
    }

    // Gestion d'un client
    private static class ClientHandler implements Runnable {//voila ce que ce thread doit faire ».

//Chaque client a son propre thread pour ne pas bloquer le serveur et gerer plusieurs connexions simultanement.
//pour gerer un seul client
        private Socket socket;//la connexion reseau vers le client
        private PrintWriter out;//flux d’ecriture (serveur → client) envoie ;
        private BufferedReader in;//flux de lecture (client → serveur) reception ;
        private String clientName;//pseudo envoye par le client a la connexion

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }//Constructeur : reçoit le Socket client et le stocke.

        @Override
        public void run() {
            try {
                in = new BufferedReader(new InputStreamReader(socket.getInputStream()));//socket.getInputStream() enveloppe par InputStreamReader puis BufferedReader pour lire lignes de texte (readLine());
                out = new PrintWriter(socket.getOutputStream(), true);//socket.getOutputStream() enveloppe par PrintWriter pour ecrire des lignes texte ; true active l’auto-flush (flush a chaque println).

                clientName = in.readLine();//Attend la premiere ligne envoyee par le client (son nom)
                if (clientName == null || clientName.trim().isEmpty()) clientName = "Anonyme";// Si la valeur est nulle ou vide, on attribue "Anonyme".

                clients.put(out, clientName);//Ajoute le client a la map clients, la cle etant le PrintWriter (permet d’envoyer des messages a ce client), la valeur etant le pseudo.
                log(" " + clientName + " connecte.");
                broadcast(" " + clientName + " a rejoint le chat !");//broadcast d’un message d’arrivee a tous les clients
                broadcastUserList();//envoi de la liste des utilisateurs mise a jour (broadcastUserList()).

                String message;
                while ((message = in.readLine()) != null) {//Tant que readLine() ne retourne pas null, ça signifie que la connexion est toujours active :
                	//le client peut continuer a envoyer des messages
                    handleMessage(message);//le serveur les traite via handleMessage(message).
                }

            } catch (IOException e) {//Si une IOException survient (socket ferme, client crash, etc.), on log la deconnexion. Le bloc finally s’execute toujours ensuite pour nettoyage.
                log(" Deconnexion : " + clientName);
            } finally {//finally s’execute toujours ensuite pour nettoyage.
                clients.remove(out);//retire le client de la map clients
                broadcast(" " + clientName + " a quitte le chat.");
                broadcastUserList();

                try { socket.close(); // dés que l’on termine avec le client, on ferme la socket
                    } catch (IOException ignored) {}
            }
        }

        private void handleMessage(String message) {//Methode qui analyse le message reçu et execute l’action correspondante (message public, prive, fichier...).
            try {
                if (message.startsWith("/pm ")) {//Si le message commence par /pm → commande de message prive.
                    String[] parts = message.split(" ", 3);//split(" ", 3) coupe la chaîne en au plus 3 parties : la commande /pm, le destinataire, et le reste (le message).
                    if (parts.length >= 3) {
                        String target = parts[1];//parts[1] = destinataire
                        String content = parts[2];//parts[2] = contenu du message.
                        sendPrivate(target, "[" + clientName + " -> Vous] " + content);
                        out.println("[Vous -> " + target + "] " + content);
                        log(" Message prive : " + clientName + " → " + target + " : " + content);
                    }
                } else if (message.startsWith("/filepm ")) {//Sinon si le message commence par /filepm → envoi prive de fichier.
                    String[] parts = message.split(" ", 3);
                    if (parts.length >= 3) {
                        String target = parts[1];
                        String fileInfo = parts[2];
                        sendPrivate(target, "__FILE__" + fileInfo);//contient generalement nomFichier::base64.
                        out.println("[Vous -> " + target + "] Fichier : " + fileInfo.split("::")[0]);
                        log(" Fichier prive : " + clientName + " → " + target + " : " + fileInfo.split("::")[0]);
                    }
                } else if (message.startsWith("__FILE__")) {//Sinon si le message commence par __FILE__ → fichier public envoye a tous
                    broadcast(message);//On appelle broadcast(message) : le message (qui contient __FILE__nom::base64) sera transmis tel quel a tous les clients.
                    log("Fichier public envoye par " + clientName + " : " + message.substring(8).split("::")[0]);
                } else {
                    broadcast("[" + clientName + "] " + message);
                    log(" Message public : " + clientName + " : " + message);
                }
            } catch (Exception e) {
                log("Erreur traitement message de " + clientName);
            }
        }

        private void sendPrivate(String targetName, String message) {
            for (var entry : clients.entrySet()) {//Parcourt clients (chaque entry contient la cle PrintWriter et la valeur String pseudo).
                if (entry.getValue().equalsIgnoreCase(targetName)) {//Si la valeur (nom) correspond (ignorant la casse), 
                    entry.getKey().println(message);//on utilise la cle (le PrintWriter) pour println(message) vers ce client
                    break;//break pour arrêter la boucle (envoi unique).
                }
            }
        }

        private void broadcast(String message) {
            for (PrintWriter c : clients.keySet()) {
                c.println(message);
            }//broadcast itere sur toutes les cles (PrintWriter) de la map clients et appelle println(message) pour envoyer le message a chaque client.

//Simple diffusion a tous les clients connectes.
        }

        private void broadcastUserList() {
            StringBuilder sb = new StringBuilder("__USERS__");//construit une chaîne speciale commençant par __USERS__
            for (String name : clients.values()) sb.append(name).append(",");//suivie d’une liste de noms separes par des virgules.
            broadcast(sb.toString());//Puis appelle broadcast(...) pour envoyer cette ligne a tous les clients ; côte client, __USERS__ est detecte et utilise pour mettre a jour la liste d’utilisateurs.
        }
    }
}
