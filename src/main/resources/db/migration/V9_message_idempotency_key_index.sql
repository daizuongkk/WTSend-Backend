ALTER TABLE messages 
ADD CONSTRAINT uk_messages_conv_sender_client_msg 
UNIQUE (conversation_id, sender_id, client_message_id);
