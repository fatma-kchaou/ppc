//Créer l’interface graphique et gérer les événements
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
//VOICE
import javax.sound.sampled.*;
//Lire, écrire et manipuler fichiers
import java.io.*;
import java.nio.file.*;
//UDP socket, paquets et adresses IP (DatagramSocket,DatagramPacket,InetAddress )
import java.net.*; 
//Collections, tableaux, encodage Base64
import java.util.*;
import java.util.Base64;

public class ClientUdp extends JFrame {
    private JPanel chatPanel;
    private JScrollPane scrollPane;
    private JTextField inputField;
    private JButton sendButton, imageButton, fileButton, voiceButton;
    private JComboBox<String> destinataireBox;
    private DatagramSocket socket;//Socket UDP pour envoyer/recevoir des paquets.
    private InetAddress serverAddress;//Adresse IP du serveur
    private int serverPort = 6000;// port de serveur
    private String clientName;

    private TargetDataLine microphone;
    private boolean isRecording = false;
    private ByteArrayOutputStream audioStream;

    public ClientUdp(String name) {
        super("Client UDP - " + name);
        this.clientName = name;
        setupGUI();
        setupNetwork();
        new Thread(this::listen).start();//lance un thread pour écouter les messages entrants en continu.
    }

    private void setupGUI() {
        chatPanel = new JPanel();
        chatPanel.setLayout(new BoxLayout(chatPanel, BoxLayout.Y_AXIS));
        scrollPane = new JScrollPane(chatPanel);
        scrollPane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_ALWAYS);

        inputField = new JTextField();
        sendButton = new JButton("Envoyer");
        imageButton = new JButton("Image");
        fileButton = new JButton("Fichier");
        voiceButton = new JButton("Vocal");

        destinataireBox = new JComboBox<>();
        destinataireBox.addItem("All");

        sendButton.addActionListener(e -> sendMessage());
        inputField.addActionListener(e -> sendMessage());
        imageButton.addActionListener(e -> sendImage());
        fileButton.addActionListener(e -> sendFile());
        voiceButton.addActionListener(e -> toggleVoiceRecording());

        JPanel bottomPanel = new JPanel(new BorderLayout());
        bottomPanel.add(destinataireBox, BorderLayout.WEST);
        bottomPanel.add(inputField, BorderLayout.CENTER);
        bottomPanel.add(sendButton, BorderLayout.EAST);

        JPanel topPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        topPanel.add(imageButton);
        topPanel.add(fileButton);
        topPanel.add(voiceButton);

        add(topPanel, BorderLayout.NORTH);
        add(scrollPane, BorderLayout.CENTER);
        add(bottomPanel, BorderLayout.SOUTH);

        setSize(500, 500);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setVisible(true);
    }

    private void setupNetwork() {
        try {
            socket = new DatagramSocket();//Créer une socket UDP locale pour envoyer/recevoir des paquets.
            //Contrairement à TCP, il n’y a pas de "connexion permanente" ; on envoie juste des datagrammes.
            serverAddress = InetAddress.getByName("localhost");//Adresse IP du serveur (localhost pour local)

            String joinMsg = "JOIN:" + clientName;
            byte[] data = joinMsg.getBytes();
            DatagramPacket packet = new DatagramPacket(data, data.length, serverAddress, serverPort);//Crée un paquet UDP contenant : data → le contenu (message de connexion).
            //data.length → longueur du message.
            //serverAddress → adresse IP du serveur.
            //serverPort → port UDP du serveur (ici 6000)
            socket.send(packet);//Envoie le paquet UDP au serveur.
            //Le serveur pourra le recevoir et enregistrer le client comme "connecté"

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Erreur reseau: " + e.getMessage());
            System.exit(1);
        }
    }

    private void sendMessage() {
        try {
            String text = inputField.getText().trim();
            if (text.isEmpty()) return;

            String destName = (String) destinataireBox.getSelectedItem();
            String message = "TO:" + destName + ":" + clientName + ":" + text;
            byte[] data = message.getBytes();
            DatagramPacket packet = new DatagramPacket(data, data.length, serverAddress, serverPort);
            socket.send(packet);
            inputField.setText("");

            addChatMessage("Moi → " + destName, text, false);

        } catch (Exception e) {
            addChatMessage("Erreur", "Erreur envoi: " + e.getMessage(), false);
        }
    }

    private void sendImage() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Choisir une image a envoyer");
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
            "Images", "jpg", "jpeg", "png", "gif", "bmp"));

        int result = chooser.showOpenDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            try {
                java.io.File file = chooser.getSelectedFile();
                byte[] imageBytes = Files.readAllBytes(file.toPath());
                String imageBase64 = Base64.getEncoder().encodeToString(imageBytes);

                String destName = (String) destinataireBox.getSelectedItem();
                sendLargeData("IMG", destName, imageBase64);

                addChatImage("Moi → " + destName, imageBytes, false);

            } catch (Exception e) {
                addChatMessage("Erreur", "Erreur envoi image: " + e.getMessage(), false);
            }
        }
    }

  private void sendFile() {
    JFileChooser chooser = new JFileChooser();
    chooser.setDialogTitle("Choisir un fichier a envoyer");

    int result = chooser.showOpenDialog(this);
    if (result == JFileChooser.APPROVE_OPTION) {
        try {
            java.io.File file = chooser.getSelectedFile();
            byte[] fileBytes = Files.readAllBytes(file.toPath());
            String fileBase64 = Base64.getEncoder().encodeToString(fileBytes);
            String fileName = file.getName();

            String destName = (String) destinataireBox.getSelectedItem();
            sendLargeData("FILE", destName, fileName + "|" + fileBase64);

            // Utiliser la version avec fileBytes
            addChatFile("Moi → " + destName, fileName, fileBytes.length, false, fileBytes);

        } catch (Exception e) {
            addChatMessage("Erreur", "Erreur envoi fichier: " + e.getMessage(), false);
        }
    }
}

    private void toggleVoiceRecording() {
        if (!isRecording) {
            startVoiceRecording();
        } else {
            stopVoiceRecording();
        }
    }

    private void startVoiceRecording() {
        try {
            AudioFormat format = new AudioFormat(8000.0f, 16, 1, true, true);
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);

            if (!AudioSystem.isLineSupported(info)) {
                JOptionPane.showMessageDialog(this, "Microphone non supporte");
                return;
            }

            microphone = (TargetDataLine) AudioSystem.getLine(info);
            microphone.open(format);
            microphone.start();

            audioStream = new ByteArrayOutputStream();
            isRecording = true;
            voiceButton.setText("Stop");
            voiceButton.setBackground(Color.RED);

            new Thread(() -> {
                byte[] buffer = new byte[1024];
                while (isRecording) {
                    int bytesRead = microphone.read(buffer, 0, buffer.length);
                    audioStream.write(buffer, 0, bytesRead);
                }
            }).start();

        } catch (Exception e) {
            addChatMessage("Erreur", "Erreur microphone: " + e.getMessage(), false);
        }
    }

    private void stopVoiceRecording() {
        isRecording = false;
        voiceButton.setText("Vocal");
        voiceButton.setBackground(null);

        if (microphone != null) {
            microphone.stop();
            microphone.close();
        }

        try {
            byte[] audioBytes = audioStream.toByteArray();
            String audioBase64 = Base64.getEncoder().encodeToString(audioBytes);

            String destName = (String) destinataireBox.getSelectedItem();
            sendLargeData("VOICE", destName, audioBase64);

            addChatVoice("Moi → " + destName, audioBytes, false);

        } catch (Exception e) {
            addChatMessage("Erreur", "Erreur envoi vocal: " + e.getMessage(), false);
        }
    }

    private void sendLargeData(String type, String destName, String data) throws Exception {
        String message = type + ":" + destName + ":" + clientName + ":" + data;
        byte[] msgBytes = message.getBytes();

        int maxChunkSize = 60000;
        if (msgBytes.length <= maxChunkSize) {
            DatagramPacket packet = new DatagramPacket(msgBytes, msgBytes.length, serverAddress, serverPort);
            socket.send(packet);
        } else {
            int chunks = (int) Math.ceil((double) msgBytes.length / maxChunkSize);
            for (int i = 0; i < chunks; i++) {
                int start = i * maxChunkSize;
                int length = Math.min(maxChunkSize, msgBytes.length - start);
                byte[] chunk = Arrays.copyOfRange(msgBytes, start, start + length);

                DatagramPacket packet = new DatagramPacket(chunk, chunk.length, serverAddress, serverPort);
                socket.send(packet);
                Thread.sleep(10); 
            }
        }
    }

    private void listen() {
        byte[] buffer = new byte[65507];
        while (true) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                String message = new String(packet.getData(), 0, packet.getLength());

                if (message.startsWith("CLIENTS:")) {
                    String[] clients = message.substring(8).split(",");
                    SwingUtilities.invokeLater(() -> {
                        destinataireBox.removeAllItems();
                        destinataireBox.addItem("All");
                        for (String c : clients) {
                            if (!c.equals(clientName)) destinataireBox.addItem(c);
                        }
                    });
                } else if (message.startsWith("IMGDATA:")) {
                    String[] parts = message.split(":", 3);
                    if (parts.length == 3) {
                        String expName = parts[1];
                        String base64 = parts[2];
                        byte[] imgBytes = Base64.getDecoder().decode(base64);
                        SwingUtilities.invokeLater(() -> addChatImage(expName, imgBytes, true));
                    }
                } else if (message.startsWith("FILEDATA:")) {
                    String[] parts = message.split(":", 4);
                    if (parts.length == 4) {
                        String expName = parts[1];
                        String fileName = parts[2];
                        String base64 = parts[3];
                        byte[] fileBytes = Base64.getDecoder().decode(base64);
                        SwingUtilities.invokeLater(() -> addChatFileReceived(expName, fileName, fileBytes));
                    }
                } else if (message.startsWith("VOICEDATA:")) {
                    String[] parts = message.split(":", 3);
                    if (parts.length == 3) {
                        String expName = parts[1];
                        String base64 = parts[2];
                        byte[] audioBytes = Base64.getDecoder().decode(base64);
                        SwingUtilities.invokeLater(() -> addChatVoice(expName, audioBytes, true));
                    }
                } else {
                    SwingUtilities.invokeLater(() -> addChatMessage("", message, true));
                }

            } catch (Exception e) {
                addChatMessage("Erreur", "Erreur reception: " + e.getMessage(), false);
                break;
            }
        }
    }

    private void addChatMessage(String sender, String text, boolean received) {
        JPanel msgPanel = new JPanel(new BorderLayout());
        JLabel label = new JLabel((sender.isEmpty() ? "" : sender + ": ") + text);
        label.setOpaque(true);
        label.setBackground(received ? new Color(230, 255, 230) : new Color(220, 220, 255));
        label.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        msgPanel.add(label, received ? BorderLayout.WEST : BorderLayout.EAST);

        chatPanel.add(msgPanel);
        chatPanel.revalidate();
        chatPanel.repaint();
        SwingUtilities.invokeLater(() ->
            scrollPane.getVerticalScrollBar().setValue(scrollPane.getVerticalScrollBar().getMaximum()));
    }

    private void addChatImage(String sender, byte[] imgBytes, boolean received) {
        JPanel msgPanel = new JPanel(new BorderLayout());

        ImageIcon icon = new ImageIcon(imgBytes);
        Image img = icon.getImage().getScaledInstance(200, 200, Image.SCALE_SMOOTH);
        icon = new ImageIcon(img);

        JLabel imgLabel = new JLabel(icon);
        imgLabel.setBorder(BorderFactory.createLineBorder(Color.GRAY, 1, true));

        JLabel senderLabel = new JLabel(sender + " a envoye une image 📷");
        senderLabel.setFont(new Font("Arial", Font.PLAIN, 12));

        JPanel container = new JPanel(new BorderLayout());
        container.add(senderLabel, BorderLayout.NORTH);
        container.add(imgLabel, BorderLayout.CENTER);

        msgPanel.add(container, received ? BorderLayout.WEST : BorderLayout.EAST);
        chatPanel.add(msgPanel);

        chatPanel.revalidate();
        chatPanel.repaint();
        SwingUtilities.invokeLater(() ->
            scrollPane.getVerticalScrollBar().setValue(scrollPane.getVerticalScrollBar().getMaximum()));
    }

    private void addChatFile(String sender, String fileName, int fileSize, boolean received, byte[] fileBytes) {
        JPanel msgPanel = new JPanel(new BorderLayout());
        JPanel filePanel = new JPanel(new BorderLayout());
        filePanel.setBackground(received ? new Color(230, 255, 230) : new Color(220, 220, 255));
        filePanel.setBorder(BorderFactory.createLineBorder(Color.GRAY, 1, true));
        JLabel fileLabel = new JLabel(fileName + " (" + formatFileSize(fileSize) + ")");
        fileLabel.setFont(new Font("Arial", Font.BOLD, 12));
        fileLabel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JLabel senderLabel = new JLabel(sender + " a envoye un fichier");
        senderLabel.setFont(new Font("Arial", Font.PLAIN, 11));
        senderLabel.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));
        JButton saveButton = new JButton("Sauvegarder");
        saveButton.addActionListener(e -> saveFile(fileName, fileBytes));
        JButton openButton = new JButton("Ouvrir");
        openButton.addActionListener(e -> openFile(fileName, fileBytes));
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttonPanel.add(saveButton);
        buttonPanel.add(openButton);
        JPanel contentPanel = new JPanel(new BorderLayout());
        contentPanel.add(fileLabel, BorderLayout.CENTER);
        contentPanel.add(buttonPanel, BorderLayout.EAST);
        filePanel.add(senderLabel, BorderLayout.NORTH);
        filePanel.add(contentPanel, BorderLayout.CENTER);
        msgPanel.add(filePanel, received ? BorderLayout.WEST : BorderLayout.EAST);
        chatPanel.add(msgPanel);
        chatPanel.revalidate();
        chatPanel.repaint();
        SwingUtilities.invokeLater(() ->
            scrollPane.getVerticalScrollBar().setValue(scrollPane.getVerticalScrollBar().getMaximum()));
    }


    private void addChatFileReceived(String sender, String fileName, byte[] fileBytes) {
        JPanel msgPanel = new JPanel(new BorderLayout());

        JPanel filePanel = new JPanel(new BorderLayout());
        filePanel.setBackground(new Color(230, 255, 230));
        filePanel.setBorder(BorderFactory.createLineBorder(Color.GRAY, 1, true));

        JLabel senderLabel = new JLabel(sender + " a envoye un fichier");
        senderLabel.setFont(new Font("Arial", Font.PLAIN, 11));
        senderLabel.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        JLabel fileLabel = new JLabel( fileName + " (" + formatFileSize(fileBytes.length) + ")");
        fileLabel.setFont(new Font("Arial", Font.BOLD, 12));
        fileLabel.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        JButton saveButton = new JButton("Sauvegarder");
        saveButton.addActionListener(e -> saveFile(fileName, fileBytes));
        saveButton.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        JButton openButton = new JButton("Ouvrir");
        openButton.addActionListener(e -> openFile(fileName, fileBytes));
        openButton.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttonPanel.setBackground(new Color(230, 255, 230));
        buttonPanel.add(saveButton);
        buttonPanel.add(openButton);

        JPanel contentPanel = new JPanel(new BorderLayout());
        contentPanel.setBackground(new Color(230, 255, 230));
        contentPanel.add(fileLabel, BorderLayout.CENTER);
        contentPanel.add(buttonPanel, BorderLayout.EAST);

        filePanel.add(senderLabel, BorderLayout.NORTH);
        filePanel.add(contentPanel, BorderLayout.CENTER);

        msgPanel.add(filePanel, BorderLayout.WEST);
        chatPanel.add(msgPanel);

        chatPanel.revalidate();
        chatPanel.repaint();
        SwingUtilities.invokeLater(() ->
            scrollPane.getVerticalScrollBar().setValue(scrollPane.getVerticalScrollBar().getMaximum()));
    }

    private void saveFile(String fileName, byte[] fileBytes) {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File(fileName));
        chooser.setDialogTitle("Sauvegarder le fichier");

        int result = chooser.showSaveDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            try {
                java.io.File file = chooser.getSelectedFile();
                Files.write(file.toPath(), fileBytes);
                JOptionPane.showMessageDialog(this, "Fichier sauvegarde avec succes!",
                    "Succes", JOptionPane.INFORMATION_MESSAGE);
            } catch (Exception e) {
                JOptionPane.showMessageDialog(this, "Erreur lors de la sauvegarde: " + e.getMessage(),
                    "Erreur", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void openFile(String fileName, byte[] fileBytes) {
        try {
            String safePrefix = "chat_";
           
            File tempFile = File.createTempFile(safePrefix, "_" + fileName);
            tempFile.deleteOnExit();
            Files.write(tempFile.toPath(), fileBytes);
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(tempFile);
            } else {
                JOptionPane.showMessageDialog(this, "Desktop API non supportee sur cette plateforme.",
                    "Erreur", JOptionPane.ERROR_MESSAGE);
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Impossible d'ouvrir le fichier: " + e.getMessage(),
                "Erreur", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void addChatVoice(String sender, byte[] audioBytes, boolean received) {
        JPanel msgPanel = new JPanel(new BorderLayout());

        JPanel voicePanel = new JPanel(new BorderLayout());
        voicePanel.setBackground(received ? new Color(230, 255, 230) : new Color(220, 220, 255));
        voicePanel.setBorder(BorderFactory.createLineBorder(Color.GRAY, 1, true));

        JLabel senderLabel = new JLabel(sender + " a envoye un message vocal");
        senderLabel.setFont(new Font("Arial", Font.PLAIN, 12));
        senderLabel.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        JButton playButton = new JButton("Ecouter");
        playButton.addActionListener(e -> playAudio(audioBytes));
        playButton.setBorder(BorderFactory.createEmptyBorder(5, 10, 5, 10));

        voicePanel.add(senderLabel, BorderLayout.NORTH);
        voicePanel.add(playButton, BorderLayout.CENTER);

        msgPanel.add(voicePanel, received ? BorderLayout.WEST : BorderLayout.EAST);
        chatPanel.add(msgPanel);

        chatPanel.revalidate();
        chatPanel.repaint();
        SwingUtilities.invokeLater(() ->
            scrollPane.getVerticalScrollBar().setValue(scrollPane.getVerticalScrollBar().getMaximum()));
    }

    private void playAudio(byte[] audioBytes) {
        new Thread(() -> {
            try {
                AudioFormat format = new AudioFormat(8000.0f, 16, 1, true, true);
                DataLine.Info info = new DataLine.Info(SourceDataLine.class, format);
                SourceDataLine speaker = (SourceDataLine) AudioSystem.getLine(info);
                speaker.open(format);
                speaker.start();
                int frameSize = format.getFrameSize();
                int validLength = audioBytes.length - (audioBytes.length % frameSize); 
                int bufferSize = 1024;
                int offset = 0;
                while (offset < validLength) {
                    int length = Math.min(bufferSize, validLength - offset);
                    speaker.write(audioBytes, offset, length);
                    offset += length;
                }
                speaker.drain();
                speaker.stop();
                speaker.close();
            } catch (Exception e) {
                e.printStackTrace();
                SwingUtilities.invokeLater(() ->
                    addChatMessage("Erreur", "Erreur lecture audio: " + e.getMessage(), false));
            }
        }).start();
    }

    private String formatFileSize(int bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        return (bytes / (1024 * 1024)) + " MB";
    }

    public static void main(String[] args) {
        String name = JOptionPane.showInputDialog("Entrez votre nom :");
        if (name != null && !name.isBlank()) {
            new ClientUdp(name.trim());
        }
    }
}
