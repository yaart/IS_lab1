import { useState } from 'react';
import {
  Box, Paper, Typography, TextField, Button, Alert, Stack, Divider
} from '@mui/material';
import { login } from '../api';

export default function LoginScreen({ onLogin }) {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    setError('');
    if (!username.trim() || !password) {
      setError('Введите имя пользователя и пароль');
      return;
    }
    setLoading(true);
    try {
      const user = await login(username.trim(), password);
      onLogin(user);
    } catch (ex) {
      setError(ex.message || 'Ошибка входа');
    } finally {
      setLoading(false);
    }
  };

  return (
    <Box sx={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', bgcolor: 'background.default', p: 2 }}>
      <Paper elevation={3} sx={{ p: 4, width: '100%', maxWidth: 420 }}>
        <Typography variant="h5" fontWeight={600} gutterBottom>IS-Lab2 — HumanBeing</Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mb: 3 }}>
          Вход в информационную систему
        </Typography>
        <Box component="form" onSubmit={submit}>
          <Stack spacing={2}>
            {error && <Alert severity="error">{error}</Alert>}
            <TextField
              label="Имя пользователя"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              autoFocus
              fullWidth
              size="small"
            />
            <TextField
              label="Пароль"
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              fullWidth
              size="small"
            />
            <Button type="submit" variant="contained" disabled={loading} fullWidth>
              {loading ? 'Вход…' : 'Войти'}
            </Button>
          </Stack>
        </Box>
        <Divider sx={{ my: 2.5 }} />
        <Typography variant="caption" color="text.secondary" component="div">
          Локальные пользователи:
          <br />admin / admin2 — ADMIN (пароль admin123)
          <br />user1 / user2 — USER (пароль user123)
        </Typography>
      </Paper>
    </Box>
  );
}
