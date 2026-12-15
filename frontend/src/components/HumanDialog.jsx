import { useState, useEffect } from 'react';
import {
  Dialog, DialogTitle, DialogContent, DialogActions,
  Button, TextField, MenuItem, FormControlLabel, Switch, Grid, Alert
} from '@mui/material';
import { fetchHuman, createHuman, updateHuman, fetchEditingStatus, fetchCoordinates, fetchCars } from '../api';
import { onEditingChange, onChange, sendEditingStatus, getClientId } from '../websocket';
import { sanitizeDecimal, parseDecimal, formatDecimal } from '../decimal';

const MOODS = ['SADNESS','APATHY','CALM','FRENZY'];
const WEAPONS = ['PISTOL','KNIFE','BAT'];

export default function HumanDialog({ open, editId, onClose, onSave, onNotify }) {
  const [n, setN] = useState('');
  const [ver, setVer] = useState(null);
  const [w, setW] = useState('');
  const [cx, setCx] = useState('');
  const [cy, setCy] = useState('0');
  const [ci, setCi] = useState('');
  const [uc, setUc] = useState(false);
  const [ca, setCa] = useState('');
  const [cai, setCai] = useState('');
  const [uca, setUca] = useState(false);
  const [m, setM] = useState('');
  const [s, setS] = useState('0');
  const [rh, setRh] = useState(false);
  const [ht, setHt] = useState(false);
  const [errs, setErrs] = useState({});
  const [l, setL] = useState(false);
  const [clist, setClist] = useState([]);
  const [crlist, setCrlist] = useState([]);
  const [isEditedByOther, setIsEditedByOther] = useState(false);
  const [remoteUpdated, setRemoteUpdated] = useState(false);

  const applyHuman = (h) => {
    setVer(h.version ?? null);
    setN(h.name||'');
    setW(h.weaponType||'');
    setCx(h.coordinates ? formatDecimal(h.coordinates.x) : '');
    setCy(h.coordinates ? formatDecimal(h.coordinates.y) : '0');
    setCi(h.coordinates ? h.coordinates.id : '');
    setUc(!!h.coordinates);
    setCa(h.car ? h.car.name : '');
    setCai(h.car ? h.car.id : '');
    setUca(!!h.car);
    setM(h.mood||'');
    setS(h.impactSpeed != null ? formatDecimal(h.impactSpeed) : '0');
    setRh(h.realHero||false);
    setHt(h.hasToothpick||false);
  };

  useEffect(() => {
    if (!open) return;
    fetchCoordinates().then(setClist).catch(() => {});
    fetchCars().then(setCrlist).catch(() => {});
    setIsEditedByOther(false);
    setRemoteUpdated(false);

    let heartbeat = null;
    let statusTimer = null;
    let unsubscribe = () => {};
    let unsubscribeEntity = () => {};

    if (editId) {
      sendEditingStatus(editId, true);
      heartbeat = setInterval(() => sendEditingStatus(editId, true), 8000);

      statusTimer = setTimeout(() => {
        fetchEditingStatus(editId)
          .then(st => {
            const others = (st && Array.isArray(st.editors) ? st.editors : [])
              .filter(c => c !== getClientId());
            setIsEditedByOther(others.length > 0);
          })
          .catch(() => {});
      }, 300);

      unsubscribe = onEditingChange((event) => {
        if (event && event.id === editId && Array.isArray(event.editors)) {
          const others = event.editors.filter(c => c !== getClientId());
          setIsEditedByOther(others.length > 0);
        }
      });

      unsubscribeEntity = onChange((event) => {
        if (!event || event.id !== editId) return;
        if (event.changeType === 'UPDATED' && !event.specialOperation) {
          // Keep the local (now stale) version: the server must reject a
          // concurrent save with 409 instead of silently overwriting.
          setRemoteUpdated(true);
        }
      });

      fetchHuman(editId).then(applyHuman).catch((ex) => {
        if (ex?.status === 404 && onNotify) {
          onNotify({ severity: 'warning', text: 'Объект уже удалён другим пользователем' });
          onClose();
        }
      });
    } else {
      setVer(null);
      setN(''); setW(''); setCx(''); setCy('0'); setCi('');
      setUc(false); setCa(''); setCai(''); setUca(false);
      setM(''); setS('0'); setRh(false); setHt(false);
    }
    setErrs({});

    return () => {
      clearInterval(heartbeat);
      clearTimeout(statusTimer);
      unsubscribe();
      unsubscribeEntity();
      if (editId) sendEditingStatus(editId, false);
    };
  }, [open, editId]);

  const save = async () => {
    if (!n.trim()) { setErrs({name:"Имя обязательно"}); return; }
    if (!w) { setErrs({weaponType:"Тип оружия обязателен"}); return; }

    const xv = parseDecimal(cx);
    const yv = parseDecimal(cy);
    if (uc) {
      if (!ci) { setErrs({"coordinates.id":"Выберите координаты"}); return; }
    } else {
      if(!Number.isFinite(xv)) { setErrs({"coordinates.x":"X — введите число"}); return; }
      if(xv > 256) { setErrs({"coordinates.x":"X должен быть ≤ 256"}); return; }
      if(!Number.isFinite(yv)) { setErrs({"coordinates.y":"Y — введите число"}); return; }
      if(yv <= -533) { setErrs({"coordinates.y":"Y должен быть > -533"}); return; }
    }

    const sv = parseDecimal(s);
    if(!Number.isFinite(sv)) { setErrs({impactSpeed:"Скорость удара — введите число"}); return; }
    if(sv > 738) { setErrs({impactSpeed:"Скорость удара должна быть ≤ 738"}); return; }

    const coords = uc
      ? { existingId: parseInt(ci) }
      : { x: xv, y: yv };

    let car = null;
    if (uca && cai) {
      car = { existingId: parseInt(cai) };
    } else if (ca.trim()) {
      car = { name: ca.trim() };
    }

    const payload = {
      name: n.trim(),
      coordinates: coords,
      realHero: rh,
      hasToothpick: ht,
      car,
      mood: m||null,
      impactSpeed: sv,
      weaponType: w,
      version: editId ? ver : undefined,
    };

    setL(true);
    try {
      if (editId) await updateHuman(editId, payload);
      else await createHuman(payload);
      onSave();
    } catch (ex) {
      if (ex.status === 409 && ex.code === 'DUPLICATE_NAME') {
        setErrs({ _general: ex.message || 'Герой с таким именем уже существует' });
      } else if (ex.status === 409) {
        const message = 'Объект был изменён или удалён другим пользователем.';
        try {
          const fresh = await fetchHuman(editId);
          applyHuman(fresh);
          setErrs({ _general: message + ' Загружены актуальные данные — проверьте поля и сохраните снова.' });
        } catch (fetchEx) {
          if (onNotify) {
            onNotify({ severity: 'warning', text: message + ' Объект удалён, диалог закрыт.' });
          }
          onClose();
        }
      } else if (ex.errors && typeof ex.errors === 'object') {
        setErrs(ex.errors);
      } else {
        setErrs({_general: ex.message||'Ошибка сервера'});
      }
    }
    setL(false);
  };

  return (
    <Dialog open={open} onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle>
        {editId ? 'Редактировать #'+editId : 'Создать HumanBeing'}
      </DialogTitle>
      <DialogContent>
        {isEditedByOther && (
          <Alert severity="warning" sx={{ mb: 2 }}>
            ⚠️ Внимание! Другой пользователь сейчас тоже редактирует этот объект.
          </Alert>
        )}
        {remoteUpdated && (
          <Alert severity="info" sx={{ mb: 2 }} onClose={() => setRemoteUpdated(false)}>
            Объект уже обновлён другим пользователем. Ваша версия устарела: при сохранении сервер
            сообщит о конфликте и предложит актуальные данные.
          </Alert>
        )}
        {errs._general && (
          <Alert severity="error" sx={{ mb: 2 }} onClose={() => setErrs(prev => ({ ...prev, _general: undefined }))}>
            {errs._general}
          </Alert>
        )}
        <Grid container spacing={2} sx={{ mt: 0.5 }}>
          <Grid item xs={7}>
            <TextField fullWidth label="Имя *" value={n} helperText={errs.name||""} error={!!errs.name||!n.trim()}
              onChange={e => setN(e.target.value)} size="small" />
          </Grid>
          <Grid item xs={5}>
            <TextField fullWidth select label="Оружие *" value={w}
              onChange={e => setW(e.target.value)} helperText={errs.weaponType||""} error={!!errs.weaponType||!w} size="small">
              <MenuItem value="">—</MenuItem>
              {WEAPONS.map(v => <MenuItem key={v} value={v}>{v}</MenuItem>)}
            </TextField>
          </Grid>
          <Grid item xs={12}>
            <FormControlLabel
              control={<Switch checked={uc} onChange={e => setUc(e.target.checked)} />}
              label="Использовать существующие координаты" />
          </Grid>
          {uc ? (
            <Grid item xs={12}>
              <TextField fullWidth select label="Координаты" value={ci}
                onChange={e => setCi(e.target.value)} size="small">
                <MenuItem value="">— выберите —</MenuItem>
                {clist.map(v => <MenuItem key={v.id} value={v.id}>#{v.id} ({v.x}, {v.y})</MenuItem>)}
              </TextField>
            </Grid>
          ) : (
            <>
              <Grid item xs={6}>
                <TextField fullWidth label="X (до 256, 2 знака)" value={cx}
                  inputProps={{ inputMode: 'decimal' }} helperText={errs["coordinates.x"]||""} error={!!errs["coordinates.x"]}
                  onChange={e => setCx(sanitizeDecimal(e.target.value, { integer: 3, fraction: 2 }))} size="small" />
              </Grid>
              <Grid item xs={6}>
                <TextField fullWidth label="Y (> -533, 2 знака)" value={cy}
                  inputProps={{ inputMode: 'decimal' }} helperText={errs["coordinates.y"]||""} error={!!errs["coordinates.y"]}
                  onChange={e => setCy(sanitizeDecimal(e.target.value, { integer: 6, fraction: 2 }))} size="small" />
              </Grid>
            </>
          )}
          <Grid item xs={12}>
            <FormControlLabel
              control={<Switch checked={uca} onChange={e => setUca(e.target.checked)} />}
              label="Использовать существующую машину" />
          </Grid>
          {uca ? (
            <Grid item xs={12}>
              <TextField fullWidth select label="Машина" value={cai}
                onChange={e => setCai(e.target.value)} size="small">
                <MenuItem value="">— выберите —</MenuItem>
                {crlist.map(v => <MenuItem key={v.id} value={v.id}>{v.name||'#С' + v.id}</MenuItem>)}
              </TextField>
            </Grid>
          ) : (
            <Grid item xs={12}>
              <TextField fullWidth label="Название машины" value={ca}
                onChange={e => setCa(e.target.value)} size="small" />
            </Grid>
          )}
          <Grid item xs={4}>
            <TextField fullWidth select label="Настроение" value={m}
              onChange={e => setM(e.target.value)} size="small">
              <MenuItem value="">Нет</MenuItem>
              {MOODS.map(v => <MenuItem key={v} value={v}>{v}</MenuItem>)}
            </TextField>
          </Grid>
          <Grid item xs={4}>
            <TextField fullWidth label="Скорость (до 738, 2 знака)" value={s}
              inputProps={{ inputMode: 'decimal' }} helperText={errs.impactSpeed||""} error={!!errs.impactSpeed}
              onChange={e => setS(sanitizeDecimal(e.target.value, { integer: 3, fraction: 2 }))} size="small" />
          </Grid>
          <Grid item xs={4}>
            <FormControlLabel
              control={<Switch checked={rh} onChange={e => setRh(e.target.checked)} />}
              label="Герой" />
            <FormControlLabel
              control={<Switch checked={ht} onChange={e => setHt(e.target.checked)} />}
              label="Зубочистка" />
          </Grid>
        </Grid>
      </DialogContent>
      <DialogActions>
        <Button onClick={() => { onClose(); setN(''); setW(''); }}>Отмена</Button>
        <Button variant="contained" onClick={save} disabled={l}>
          {editId ? 'Сохранить' : 'Создать'}
        </Button>
      </DialogActions>
    </Dialog>
  );
}