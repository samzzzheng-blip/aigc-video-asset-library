-- Optional, local demonstration only. Password: FrameDemo2026
INSERT INTO users(username,password_hash)
SELECT 'studio_demo','$2a$10$Usi3OpatGeP34SXmZ0W87OdCcnj0TFtvHKq2IankKmV1v7S8I0Ws2'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE username='studio_demo');
