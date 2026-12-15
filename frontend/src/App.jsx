import { useState, useEffect } from 'react';
import {
  Box, AppBar, Toolbar, Typography, Chip, Container, Tabs, Tab,
  Snackbar, Alert, CircularProgress, Button
} from '@mui/material';
import LogoutIcon from '@mui/icons-material/Logout';
import PersonIcon from '@mui/icons-material/Person';
import { connect, disconnect, onSpecialOperation } from './websocket';
import { fetchMe, logout, setUnauthorizedHandler } from './api';
import LoginScreen from './components/LoginScreen';
import HumansTable from './components/HumansTable';
import SpecialOps from './components/SpecialOps';
import ImportTab from './components/ImportTab';
import ImportHistoryTab from './components/ImportHistoryTab';

export default function App() {
  const [user, setUser] = useState(undefined);
  const [tab, setTab] = useState(0);
  const [notice, setNotice] = useState(null);

  useEffect(() => {
    let alive = true;
    fetchMe()
      .then((me) => { if (alive) setUser(me); })
      .catch(() => { if (alive) setUser(null); });
    return () => { alive = false; };
  }, []);

  useEffect(() => {
    return setUnauthorizedHandler(() => {
      setUser(null);
      setTab(0);
      setNotice({ severity: 'warning', text: 'Сессия истекла или требуется вход. Войдите снова.' });
    });
  }, []);

  useEffect(() => {
    if (!user) return undefined;
    connect();
    return onSpecialOperation((event) => {
      if (!event) return;
      const ids = Array.isArray(event.ids) ? event.ids : [];
      const shown = ids.slice(0, 10);
      const suffix = ids.length > shown.length ? ', …' : '';
      const list = shown.length ? ` (#${shown.join(', #')}${suffix})` : '';
      if (event.action === 'DELETE_WITHOUT_TOOTHPICK') {
        setNotice({
          severity: 'warning',
          text: `Специальная операция выполнена: удалено героев без зубочисток — ${ids.length}${list}`,
        });
      } else if (event.action === 'TRANSFER_TO_LADA') {
        setNotice({
          severity: 'info',
          text: `Специальная операция выполнена: пересажено на Lada Kalina — ${ids.length}${list}`,
        });
      } else {
        setNotice({ severity: 'info', text: 'Специальная операция выполнена' });
      }
    });
  }, [user]);

  const handleLogout = async () => {
    try { await logout(); } catch (e) {}
    disconnect();
    setUser(null);
    setTab(0);
    setNotice(null);
  };

  if (user === undefined) {
    return (
      <Box sx={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
        <CircularProgress />
      </Box>
    );
  }

  if (!user) {
    return (
      <>
        <LoginScreen onLogin={(u) => { setNotice(null); setUser(u); }} />
        <Snackbar open={!!notice} autoHideDuration={5000} onClose={() => setNotice(null)}
          anchorOrigin={{ vertical: 'top', horizontal: 'center' }}>
          {notice ? (
            <Alert severity={notice.severity} onClose={() => setNotice(null)} sx={{ width: '100%' }}>
              {notice.text}
            </Alert>
          ) : undefined}
        </Snackbar>
      </>
    );
  }

  return (
    <Box sx={{ minHeight: '100vh' }}>
      <AppBar position="sticky">
        <Toolbar sx={{ gap: 1, minHeight: { xs: 48, sm: 64 }, py: { xs: 0.5, sm: 0 } }}>
          <Typography
            variant="h6"
            noWrap
            sx={{ flexGrow: 1, minWidth: 0, fontSize: { xs: '1rem', sm: '1.25rem' } }}
          >
            IS-Lab2 — HumanBeing
          </Typography>
          <Chip
            icon={<PersonIcon />}
            label={user.username}
            size="small"
            sx={{ color: 'white', borderColor: 'rgba(255,255,255,0.5)', maxWidth: 130 }}
            variant="outlined"
          />
          <Chip
            label={user.role}
            size="small"
            color={user.role === 'ADMIN' ? 'secondary' : 'default'}
            sx={{ fontWeight: 600 }}
          />
          <Button
            color="inherit"
            startIcon={<LogoutIcon />}
            onClick={handleLogout}
            sx={{ minWidth: 0, px: { xs: 1, sm: 2 } }}
          >
            <Box component="span" sx={{ display: { xs: 'none', sm: 'inline' } }}>Выйти</Box>
          </Button>
        </Toolbar>
        <Tabs
          value={tab}
          onChange={(_, v) => setTab(v)}
          variant="scrollable"
          scrollButtons="auto"
          allowScrollButtonsMobile
          textColor="inherit"
          indicatorColor="secondary"
          sx={{ px: { xs: 0, sm: 2 } }}
        >
          <Tab
            label="Таблица объектов"
            sx={{ minWidth: 'auto', px: { xs: 1.25, sm: 2 }, fontSize: { xs: '0.8rem', sm: '0.875rem' } }}
          />
          <Tab
            label="Специальные операции"
            sx={{ minWidth: 'auto', px: { xs: 1.25, sm: 2 }, fontSize: { xs: '0.8rem', sm: '0.875rem' } }}
          />
          <Tab
            label="Импорт"
            sx={{ minWidth: 'auto', px: { xs: 1.25, sm: 2 }, fontSize: { xs: '0.8rem', sm: '0.875rem' } }}
          />
          <Tab
            label="История импорта"
            sx={{ minWidth: 'auto', px: { xs: 1.25, sm: 2 }, fontSize: { xs: '0.8rem', sm: '0.875rem' } }}
          />
        </Tabs>
      </AppBar>
      <Container maxWidth="xl" sx={{ py: 3 }}>
        {tab === 0 && <HumansTable />}
        {tab === 1 && <SpecialOps />}
        {tab === 2 && <ImportTab onOpenHistory={() => setTab(3)} />}
        {tab === 3 && <ImportHistoryTab />}
      </Container>
      <Snackbar open={!!notice} autoHideDuration={6000} onClose={() => setNotice(null)}
        anchorOrigin={{ vertical: 'top', horizontal: 'center' }}>
        {notice ? (
          <Alert severity={notice.severity} onClose={() => setNotice(null)} sx={{ width: '100%' }}>
            {notice.text}
          </Alert>
        ) : undefined}
      </Snackbar>
    </Box>
  );
}
