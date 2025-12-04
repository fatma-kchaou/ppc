import javax.sound.sampled.*;
import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

public class ClientSimple extends JFrame {
    private JTextField textField, nameField;
    private JButton privateButton, publicButton;
    private JButton filePrivateButton, filePublicButton;
    private JButton recordButton;
    private PrintWriter out;//PrintWriter → permet d’envoyer du texte au serveur. writer flux de sortie. et Print filtre qui permet d’écrire des données formatées en texte.
    private BufferedReader in;//BufferedReader → permet de lire du texte envoyé par le serveur. reader flux d’entrée. Buffered → tampon pour lire efficacement du texte.
    private Socket socket; // Socket TCP Socket → crée la connexion TCP. tunnel de communication entre client et serveur. 
    private boolean connected = false; // Indique si connecté au serveur
    private DefaultListModel<String> userListModel;
    private JList<String> userList;
    private JPanel messagePanel;
    private JScrollPane scrollPane;
    private String clientName;

    private boolean recording = false;
    private ByteArrayOutputStream audioBuffer;
    private TargetDataLine line;
    private AudioFormat audioFormat;

    // Pour lecture audio
    private Clip activeClip = null;
    private boolean isPaused = false;
    private int pausePosition = 0;

    public ClientSimple() {
        setTitle("Chat TCP privé/public + fichiers + vocal");
        setSize(900, 500);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        // Panel des messages
        messagePanel = new JPanel();
        messagePanel.setLayout(new BoxLayout(messagePanel, BoxLayout.Y_AXIS));
        scrollPane = new JScrollPane(messagePanel);
        add(scrollPane, BorderLayout.CENTER);

        // Liste des utilisateurs
        userListModel = new DefaultListModel<>();
        userList = new JList<>(userListModel);
        userList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane userScroll = new JScrollPane(userList);
        userScroll.setPreferredSize(new Dimension(150, 0));
        userScroll.setBorder(BorderFactory.createTitledBorder("Utilisateurs"));
        add(userScroll, BorderLayout.EAST);

        // Panel du haut (connexion)
        JPanel topPanel = new JPanel(new FlowLayout());
        topPanel.add(new JLabel("Nom :"));
        nameField = new JTextField(12);
        topPanel.add(nameField);
        JButton connectButton = new JButton("Se connecter");
        topPanel.add(connectButton);
        add(topPanel, BorderLayout.NORTH);

        // Panel du bas (message + boutons)
        JPanel bottomPanel = new JPanel(new BorderLayout());
        textField = new JTextField();
        bottomPanel.add(textField, BorderLayout.CENTER);

        privateButton = new JButton("Envoyer Privé");
        publicButton = new JButton("Envoyer à Tous");
        filePrivateButton = new JButton("Fichier Privé");
        filePublicButton = new JButton("Fichier Tous");
        recordButton = new JButton("Enregistrer");

        JPanel btnPanel = new JPanel(new FlowLayout());
        btnPanel.add(privateButton);
        btnPanel.add(publicButton);
        btnPanel.add(filePrivateButton);
        btnPanel.add(filePublicButton);
        btnPanel.add(recordButton);
        bottomPanel.add(btnPanel, BorderLayout.EAST);
        add(bottomPanel, BorderLayout.SOUTH);

        // Listeners
        connectButton.addActionListener(e -> connectToServer(connectButton));
        privateButton.addActionListener(e -> sendMessage(true));
        publicButton.addActionListener(e -> sendMessage(false));
        filePrivateButton.addActionListener(e -> sendFile(true));
        filePublicButton.addActionListener(e -> sendFile(false));
        textField.addActionListener(e -> sendMessage(false));
        recordButton.addActionListener(e -> {
            if (!recording) {
                startRecording();
                recordButton.setText("Stop");
            } else {
                stopRecording();
                recordButton.setText("Enregistrer");
            }
        });

        setVisible(true);
    }

    private void connectToServer(JButton connectButton) {
        String name = nameField.getText().trim();
        if (name.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Entrez un nom !");
            return;
        }
        clientName = name;
        new Thread(() -> {
            try {
                //Connexion au serveur
                socket = new Socket("localhost", 5000);//Connexion au serveur TCP sur localhost:5000
                out = new PrintWriter(socket.getOutputStream(), true);//Flux de sortie pour envoyer des messages au serveur
                //PrintWriter : pour envoyer du texte formaté au serveur
                //true → auto-flush apres chaque println
                //socket.getOutputStream() : flux de sortie brut du socket TCP
                //BufferedReader : pour lire du texte envoyé par le serveur
                //InputStreamReader : convertit les bytes du socket en caractères
                //socket.getInputStream() : flux d’entrée brut du socket TCP
                //BufferedReader : pour lire efficacement du texte ligne par ligne
                in = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                connected = true;//Indique que la connexion est établie
                SwingUtilities.invokeLater(() -> connectButton.setEnabled(false));
                out.println(clientName);

                String msg;
                while ((msg = in.readLine()) != null) {
                    if (msg.startsWith("__USERS__")) {
                        String[] names = msg.substring(9).split(",");
                        SwingUtilities.invokeLater(() -> updateUserList(names));
                    } else if (msg.startsWith("__FILE__")) {
                        String[] parts = msg.split("::", 2);
                        if (parts.length == 2) handleIncomingFile(parts[0].substring(8), parts[1]);
                    } else {
                        addMessage(msg);
                    }
                }
            } catch (IOException e) {
                addMessage("Connexion fermée !");
                connected = false;//Indique que la connexion est fermée
            }
        }).start();
    }

    private void updateUserList(String[] names) {
        userListModel.clear();
        for (String n : names) {
            if (!n.isEmpty() && !n.equals(clientName)) {
                userListModel.addElement(n);
            }
        }
        if (!userListModel.isEmpty()) userList.setSelectedIndex(0);
    }

    private void sendMessage(boolean isPrivate) {
        if (!connected || out == null) return;
        String msg = textField.getText().trim();
        if (msg.isEmpty()) return;

        if (isPrivate) {
            String target = userList.getSelectedValue();
            if (target == null) {
                JOptionPane.showMessageDialog(this, "Sélectionnez un destinataire !");
                return;
            }
            out.println("/pm " + target + " " + msg);
            addMessage("[Moi -> " + target + "] " + msg);
        } else {
            out.println(msg);
            addMessage("Moi : " + msg);
        }
        textField.setText("");
    }

    private void sendFile(boolean isPrivate) {
        if (!connected || out == null) return;
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File file = chooser.getSelectedFile();
        try {
            byte[] data = Files.readAllBytes(file.toPath());
            String base64 = Base64.getEncoder().encodeToString(data);

            String extension = getFileExtension(file.getName()).toLowerCase();
            boolean isImage = extension.equals("png") || extension.equals("jpg") || extension.equals("jpeg") || extension.equals("gif");
            boolean isAudio = extension.equals("wav") || extension.equals("au") || extension.equals("aiff");

            if (isPrivate) {
                String target = userList.getSelectedValue();
                if (target == null) {
                    JOptionPane.showMessageDialog(this, "Sélectionnez un destinataire !");
                    return;
                }
                out.println("/filepm " + target + " " + file.getName() + "::" + base64);

                if (isImage) addImage("Moi -> " + target, data);
                else if (isAudio) addAudioLink("Moi -> " + target, file.getName(), data);
                else addFileLink("[Moi -> " + target + "]", file.getName(), data);
            } else {
                out.println("__FILE__" + file.getName() + "::" + base64);

                if (isImage) addImage("Fichier envoyé à tous", data);
                else if (isAudio) addAudioLink("Fichier envoyé à tous", file.getName(), data);
                else addFileLink("Fichier envoyé à tous", file.getName(), data);
            }
        } catch (IOException e) {
            addMessage("Erreur d’envoi du fichier.");
        }
    }

    private void handleIncomingFile(String fileName, String base64) {
        try {
            byte[] data = Base64.getDecoder().decode(base64);
            String extension = getFileExtension(fileName).toLowerCase();
            boolean isImage = extension.equals("png") || extension.equals("jpg") || extension.equals("jpeg") || extension.equals("gif");
            boolean isAudio = extension.equals("wav") || extension.equals("au") || extension.equals("aiff");

            if (isImage) addImage("Fichier reçu", data);
            else if (isAudio) addAudioLink("Message vocal", fileName, data);
            else addFileLink("Fichier reçu", fileName, data);
        } catch (Exception e) {
            addMessage("Impossible d’ouvrir le fichier " + fileName);
        }
    }

    private void addFileLink(String labelText, String fileName, byte[] data) {
        JPanel filePanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        filePanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel linkLabel = new JLabel("<html><a href='#'>" + fileName + "</a></html>");
        linkLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        linkLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                openTempFile(fileName, data);
            }
        });
        JButton openBtn = new JButton("Ouvrir");
        openBtn.addActionListener(e -> openTempFile(fileName, data));
        JButton saveBtn = new JButton("Télécharger");
        saveBtn.addActionListener(e -> saveFile(fileName, data));

        JLabel senderLabel = new JLabel(labelText + " : ");
        senderLabel.setFont(senderLabel.getFont().deriveFont(Font.BOLD));

        filePanel.add(senderLabel);
        filePanel.add(linkLabel);
        filePanel.add(openBtn);
        filePanel.add(saveBtn);
        addMessageComponent(filePanel);
    }

    private void addImage(String labelText, byte[] data) {
        try {
            ImageIcon icon = new ImageIcon(data);
            Image scaled = icon.getImage().getScaledInstance(200, -1, Image.SCALE_SMOOTH);
            JLabel imgLabel = new JLabel(new ImageIcon(scaled));
            imgLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            JLabel senderLabel = new JLabel(labelText + " :");
            senderLabel.setFont(senderLabel.getFont().deriveFont(Font.BOLD));
            senderLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.add(senderLabel);
            panel.add(imgLabel);

            addMessageComponent(panel);
        } catch (Exception e) {
            addMessage("Impossible d’afficher l’image.");
        }
    }

    private void addAudioLink(String labelText, String fileName, byte[] data) {
        JPanel audioPanel = new JPanel(new FlowLayout(FlowLayout.LEFT));
        audioPanel.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel senderLabel = new JLabel(labelText + " : ");
        senderLabel.setFont(senderLabel.getFont().deriveFont(Font.BOLD));

        JButton playBtn = new JButton("Lire");
        JButton pauseBtn = new JButton("Pause");
        JButton stopBtn = new JButton("Stop");

        pauseBtn.setEnabled(false);
        stopBtn.setEnabled(false);

        playBtn.addActionListener(e -> {
            try {
                if (activeClip != null && activeClip.isActive()) {
                    activeClip.stop();
                    activeClip.close(); // dés qu'on lit un nouveau clip on ferme l'ancien
                }

                File temp = File.createTempFile("chat_audio_", "_" + fileName);
                try (ByteArrayInputStream bais = new ByteArrayInputStream(data)) {
                    AudioSystem.write(
                        new AudioInputStream(bais, getAudioFormat(), data.length / getAudioFormat().getFrameSize()),
                        AudioFileFormat.Type.WAVE,
                        temp
                    );
                }
                temp.deleteOnExit();

                AudioInputStream audioStream = AudioSystem.getAudioInputStream(temp);
                activeClip = AudioSystem.getClip();
                activeClip.open(audioStream);

                activeClip.start();

                pauseBtn.setEnabled(true);
                stopBtn.setEnabled(true);

                activeClip.addLineListener(ev -> {
                    if (ev.getType() == LineEvent.Type.STOP && !isPaused) {
                        pausePosition = 0;
                        activeClip.setFramePosition(0);
                        pauseBtn.setEnabled(false);
                        stopBtn.setEnabled(false);
                    }
                });

            } catch (Exception ex) {
                addMessage("Impossible de lire le message vocal " + fileName);
            }
        });

        pauseBtn.addActionListener(e -> {
            if (!isPaused) {
                pausePosition = activeClip.getFramePosition();
                activeClip.stop();
                isPaused = true;
                pauseBtn.setText("Reprendre");
            } else {
                activeClip.setFramePosition(pausePosition);
                activeClip.start();
                isPaused = false;
                pauseBtn.setText("Pause");
            }
        });

        stopBtn.addActionListener(e -> {
            if (activeClip != null) {
                isPaused = false;
                pausePosition = 0;
                activeClip.stop();
                activeClip.setFramePosition(0);
                pauseBtn.setText("Pause");
                pauseBtn.setEnabled(false);
                stopBtn.setEnabled(false);
            }
        });

        JButton saveBtn = new JButton("Télécharger");
        saveBtn.addActionListener(e2 -> saveFile(fileName, data));

        audioPanel.add(senderLabel);
        audioPanel.add(playBtn);
        audioPanel.add(pauseBtn);
        audioPanel.add(stopBtn);
        audioPanel.add(saveBtn);

        addMessageComponent(audioPanel);
    }

    private AudioFormat getAudioFormat() {
        return new AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            44100f,
            16,
            1,
            2,
            44100f,
            false
        );
    }

    private void startRecording() {
        try {
            audioFormat = getAudioFormat();
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, audioFormat);

            line = (TargetDataLine) AudioSystem.getLine(info);
            line.open(audioFormat);
            line.start();

            audioBuffer = new ByteArrayOutputStream();
            recording = true;

            new Thread(() -> {
                byte[] buffer = new byte[4096];
                while (recording) {
                    int count = line.read(buffer, 0, buffer.length);
                    if (count > 0) {
                        audioBuffer.write(buffer, 0, count);
                    }
                }
            }).start();

        } catch (Exception e) {
            addMessage("Impossible de démarrer l'enregistrement audio.");
        }
    }

    private void stopRecording() {
        try {
            recording = false;

            line.stop();
            line.close(); //dés qu'on arrête l'enregistrement on ferme la ligne

            byte[] rawAudio = audioBuffer.toByteArray();

            ByteArrayOutputStream wavOut = new ByteArrayOutputStream();

            try (AudioInputStream ais = new AudioInputStream(
                    new ByteArrayInputStream(rawAudio),
                    getAudioFormat(),
                    rawAudio.length / getAudioFormat().getFrameSize()
            )) {
                AudioSystem.write(ais, AudioFileFormat.Type.WAVE, wavOut);
            }

            byte[] wavData = wavOut.toByteArray();
            sendAudioMessage(wavData);

        } catch (Exception e) {
            addMessage("Erreur lors de l'arrêt de l'enregistrement.");
        }
    }

    private void sendAudioMessage(byte[] data) {
        if (!connected || out == null) return;
        try {
            String fileName = "message_vocal.wav";
            String base64 = Base64.getEncoder().encodeToString(data);
            out.println("__FILE__" + fileName + "::" + base64);
            addAudioLink("Moi", fileName, data);
        } catch (Exception e) {
            addMessage("Erreur lors de l'envoi du message vocal.");
        }
    }

    private void openTempFile(String fileName, byte[] data) {
        try {
            Path tempPath = Files.createTempFile("chat_", "_" + fileName);
            Files.write(tempPath, data);
            Desktop.getDesktop().open(tempPath.toFile());
        } catch (IOException e) {
            addMessage("Impossible d’ouvrir le fichier " + fileName);
        }
    }

    private void saveFile(String fileName, byte[] data) {
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File(fileName));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                Files.write(chooser.getSelectedFile().toPath(), data);
                JOptionPane.showMessageDialog(this, "Fichier enregistré !");
            } catch (IOException e) {
                JOptionPane.showMessageDialog(this, "Erreur lors de l’enregistrement !");
            }
        }
    }

    private void addMessage(String msg) {
        JLabel label = new JLabel(msg);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        addMessageComponent(label);
    }

    private void addMessageComponent(JComponent comp) {
        SwingUtilities.invokeLater(() -> {
            messagePanel.add(comp);
            messagePanel.add(Box.createVerticalStrut(5));
            messagePanel.revalidate();
            scrollPane.getVerticalScrollBar().setValue(scrollPane.getVerticalScrollBar().getMaximum());
        });
    }

    private String getFileExtension(String name) {
        int dot = name.lastIndexOf('.');
        return (dot >= 0) ? name.substring(dot + 1) : "";
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(ClientSimple::new);
    }
}
