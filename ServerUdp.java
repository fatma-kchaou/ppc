//Créer l’interface graphique et gérer les événements
import javax.swing.*;
import java.awt.*;
//pour UDP DatagramSocket → private DatagramSocket socket; 
//et socket = new DatagramSocket(port); (création de la socket serveur)
//DatagramPacket → DatagramPacket packet = new DatagramPacket(buffer, buffer.length); et pour envoyer : DatagramPacket pkt = new DatagramPacket(data, data.length, c.address, c.port);
//InetAddress → InetAddress clientAddr = packet.getAddress(); et c.address pour envoyer les paquets
import java.net.*;
//pour les collections (Set, HashSet, Objects).
import java.util.*;
//liste typée pour stocker les noms de clients.
import java.util.List;

public class ServerUdp extends JFrame {
    private JTextArea logArea;
    private DatagramSocket socket;
    private int port = 6000;// Port sur lequel le serveur écoute

    private Set<ClientInfo> clients = new HashSet<>();// Ensemble contenant les clients connectés
    // HashSet pour éviter les doublons (même adresse + port)
    public ServerUdp() {
        super("Serveur UDP Chat");
        setupGUI();
        startServer();// Démarrage du serveur UDP
    }

    private void setupGUI() {
        logArea = new JTextArea();
        logArea.setEditable(false);
        JScrollPane scroll = new JScrollPane(logArea);

        add(scroll, BorderLayout.CENTER);
        setSize(500, 400);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setVisible(true);
    }

    private void startServer() {
        try {
            // idha matesnaach socket serveur n'ecoute le reseau =>aucun messages mn clients réçus
            socket = new DatagramSocket(port);// Création de la socket serveur sur le port 6000
            logArea.append(" Serveur demarre sur le port " + port + "\n");

            new Thread(() -> {
                // Thread séparé pour écouter en continu les messages UDP
                byte[] buffer = new byte[65507];  // Taille maximale d'un paquet UDP
                while (true) {
                    try {
                        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                        socket.receive(packet);// Réception du paquet UDP (bloquant)

                        String message = new String(packet.getData(), 0, packet.getLength());
                        InetAddress clientAddr = packet.getAddress();// Adresse IP du client
                        int clientPort = packet.getPort();// Port du client

                        if (message.startsWith("JOIN:")) {
                            String name = message.substring(5);
                            clients.add(new ClientInfo(clientAddr, clientPort, name));
                            broadcastClientList();
                            String logMsg = "Client inscrit: " + name;
                            SwingUtilities.invokeLater(() -> logArea.append(logMsg + "\n"));
                            continue;
                        }

                        if (message.startsWith("TO:")) {
                            String[] parts = message.split(":", 4); 
                            if (parts.length == 4) {
                                String destName = parts[1];
                                String expName = parts[2];
                                String msgText = parts[3];

                                if (destName.equals("All")) {
                                    for (ClientInfo c : clients) {
                                        sendToClient(c, expName + ": " + msgText);
                                    }
                                } else {
                                    clients.stream()
                                            .filter(c -> c.name.equals(destName))
                                            .findFirst()
                                            .ifPresent(c -> sendToClient(c, expName + ": " + msgText));
                                }

                                String logMsg = "Message de " + expName + " a " + destName + ": " + msgText;
                                SwingUtilities.invokeLater(() -> logArea.append(logMsg + "\n"));
                            }
                        }

                        if (message.startsWith("IMG:")) {
                            String[] parts = message.split(":", 4); 
                            if (parts.length == 4) {
                                String destName = parts[1];
                                String expName = parts[2];
                                String base64 = parts[3];

                                if (destName.equals("All")) {
                                    for (ClientInfo c : clients) {
                                        sendToClient(c, "IMGDATA:" + expName + ":" + base64);
                                    }
                                } else {
                                    clients.stream()
                                            .filter(c -> c.name.equals(destName))
                                            .findFirst()
                                            .ifPresent(c -> sendToClient(c, "IMGDATA:" + expName + ":" + base64));
                                }

                                String logMsg = "Image envoyee par " + expName + " a " + destName;
                                SwingUtilities.invokeLater(() -> logArea.append(logMsg + "\n"));
                            }
                        }

                        if (message.startsWith("FILE:")) {
                            String[] parts = message.split(":", 4); 
                            if (parts.length == 4) {
                                String destName = parts[1];
                                String expName = parts[2];
                                String fileData = parts[3];
                                
                                int pipeIndex = fileData.indexOf('|');
                                if (pipeIndex > 0) {
                                    String fileName = fileData.substring(0, pipeIndex);
                                    String base64 = fileData.substring(pipeIndex + 1);

                                    String forwardMsg = "FILEDATA:" + expName + ":" + fileName + ":" + base64;

                                    if (destName.equals("All")) {
                                        for (ClientInfo c : clients) {
                                            sendToClient(c, forwardMsg);
                                        }
                                    } else {
                                        clients.stream()
                                                .filter(c -> c.name.equals(destName))
                                                .findFirst()
                                                .ifPresent(c -> sendToClient(c, forwardMsg));
                                    }

                                    String logMsg = "Fichier '" + fileName + "' envoye par " + expName + " a " + destName;
                                    SwingUtilities.invokeLater(() -> logArea.append(logMsg + "\n"));
                                }
                            }
                        }

                        if (message.startsWith("VOICE:")) {
                            String[] parts = message.split(":", 4); 
                            if (parts.length == 4) {
                                String destName = parts[1];
                                String expName = parts[2];
                                String base64 = parts[3];

                                if (destName.equals("All")) {
                                    for (ClientInfo c : clients) {
                                        sendToClient(c, "VOICEDATA:" + expName + ":" + base64);
                                    }
                                } else {
                                    clients.stream()
                                            .filter(c -> c.name.equals(destName))
                                            .findFirst()
                                            .ifPresent(c -> sendToClient(c, "VOICEDATA:" + expName + ":" + base64));
                                }

                                String logMsg = "Message vocal envoye par " + expName + " a " + destName;
                                SwingUtilities.invokeLater(() -> logArea.append(logMsg + "\n"));
                            }
                        }

                    } catch (Exception e) {
                        SwingUtilities.invokeLater(() -> logArea.append("Erreur reception : " + e.getMessage() + "\n"));
                    }
                }
            }).start();

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Erreur serveur : " + e.getMessage());
            System.exit(1);
        }
    }

    private void sendToClient(ClientInfo c, String message) {
        try {
            byte[] data = message.getBytes();     // Créer un paquet UDP et l’envoyer au client c
            DatagramPacket pkt = new DatagramPacket(data, data.length, c.address, c.port);
            socket.send(pkt);
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> logArea.append("Erreur envoi a " + c.name + "\n"));
        }
    }

    private void broadcastClientList() {
        String clientList = "CLIENTS:" + String.join(",", getClientNames());
        for (ClientInfo c : clients) {
            sendToClient(c, clientList);
        }
    }

    private List<String> getClientNames() {
        List<String> names = new ArrayList<>();
        for (ClientInfo c : clients) {
            names.add(c.name);
        }
        return names;
    }

    static class ClientInfo {
        InetAddress address; // IP du client
        int port; // Port du client
        String name; // Nom choisi par le client

        ClientInfo(InetAddress addr, int port, String name) {
            this.address = addr;
            this.port = port;
            this.name = name;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ClientInfo)) return false;
            ClientInfo c = (ClientInfo) o;
            return port == c.port && address.equals(c.address);
        }

        @Override
        public int hashCode() {
            return Objects.hash(address, port);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(ServerUdp::new);
    }
}