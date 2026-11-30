import { initializeApp } from "https://www.gstatic.com/firebasejs/10.12.2/firebase-app.js";
import {
  getAuth, onAuthStateChanged, signInWithEmailAndPassword, signOut
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js";
import {
  getFirestore, collection, doc, getDoc, getDocs, query, orderBy
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-firestore.js";
import {
  getFunctions, httpsCallable
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-functions.js";

/* Config Web créée avec `firebase apps:create WEB` sur uberkms-b05fa. */
const firebaseConfig = {
  apiKey: "AIzaSyCcm3UDHr_etJGtWevkZ9Oi-G7_7wnq2Ak",
  authDomain: "uberkms-b05fa.firebaseapp.com",
  projectId: "uberkms-b05fa",
  appId: "1:955333116778:web:39e76efa73ac95e4515b13",
  storageBucket: "uberkms-b05fa.firebasestorage.app",
  messagingSenderId: "955333116778"
};

const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app);
const fns = getFunctions(app, "us-central1");

const $ = (id) => document.getElementById(id);
const esc = (value) => String(value ?? "").replace(/[&<>"']/g, (c) => ({
  "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
}[c]));

const state = {
  adminId: "",
  adminToken: "",
  users: [], drivers: [], rides: [], payments: [], documents: [], tickets: [], rankings: [],
  rankingTiers: {}, rankingAggregates: null,
  loaded: false
};

const PAGE_META = {
  dashboard: ["Tableau de bord", "Vue d’ensemble de l’activité SafeRide"],
  drivers: ["Chauffeurs & documents", "Vérification des profils et des pièces envoyées"],
  rides: ["Courses", "En cours, terminées et historique"],
  payments: ["Paiements", "Orange Money, MTN MoMo, espèces et portefeuille"],
  users: ["Utilisateurs", "Clients, chauffeurs et administrateurs"],
  ranking: ["Classement des chauffeuses", "Moyenne calculée et primes mensuelles indicatives"],
  support: ["Réclamations & chat", "Échanges avec les utilisateurs"]
};

const BACKEND_URL = "https://us-central1-uberkms-b05fa.cloudfunctions.net";

const DOC_STATUSES = ["en_attente", "valide", "refuse", "document_complementaire_demande"];

/* ---------------------------- Utils ---------------------------- */
function dateOf(value) {
  if (!value) return null;
  if (typeof value.toDate === "function") return value.toDate();
  if (value instanceof Date) return value;
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? null : d;
}
function fmtDate(value) {
  const d = dateOf(value);
  return d ? d.toLocaleString("fr-FR", { dateStyle: "short", timeStyle: "short" }) : "—";
}
function fmtAmount(value) {
  const n = Number(value || 0);
  return new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 0 }).format(n) + " XAF";
}
function initials(name, email) {
  const words = String(name || email || "?").trim().split(/\s+/).filter(Boolean);
  return words.length >= 2 ? (words[0][0] + words[1][0]).toUpperCase() : String(words[0] || "?").slice(0, 2).toUpperCase();
}
function userName(uid) {
  const u = state.users.find((x) => x.id === uid);
  if (!u) return "Utilisateur inconnu";
  return [u.prenom, u.nom].filter(Boolean).join(" ") || u.email || `Compte ${uid.slice(0, 6)}`;
}
function driverName(uid) {
  if (!uid) return "Non assignée";
  const d = state.drivers.find((x) => x.id === uid);
  if (d?.nomComplet) return d.nomComplet;
  const u = state.users.find((x) => x.id === uid);
  return u ? userName(uid) : "Chauffeuse inconnue";
}
function profileLabel(status) {
  return ({
    valide: "Validé", en_attente: "En vérification", rejete: "Rejeté",
    suspendu: "Suspendu", documents_complementaires_demandes: "Docs complémentaires"
  })[status] || status || "Inconnu";
}
function profilePill(status) {
  const cls = status === "valide" ? "pill-green" : status === "rejete" || status === "suspendu" ? "pill-red"
    : status === "documents_complementaires_demandes" ? "pill-blue" : "pill-amber";
  return `<span class="pill ${cls}">${esc(profileLabel(status))}</span>`;
}
function rideStatusLabel(status) {
  return ({
    en_attente: "En attente", programmee: "Programmée", acceptee: "Acceptée",
    chauffeur_en_route: "Chauffeur en route", arrivee: "Arrivée", en_cours: "En cours",
    terminee: "Terminée", annulee: "Annulée"
  })[status] || status || "—";
}
function ridePill(status) {
  const cls = status === "terminee" ? "pill-green" : status === "annulee" ? "pill-red"
    : ["en_cours", "acceptee", "chauffeur_en_route", "arrivee"].includes(status) ? "pill-blue" : "pill-amber";
  return `<span class="pill ${cls}">${esc(rideStatusLabel(status))}</span>`;
}
function paymentPill(status) {
  const labels = {
    en_attente: "Espèces à régler", en_cours: "En cours", autorise: "Pré-autorisé",
    reussi: "Capturé", echec: "Échec", expire: "Expiré", rembourse: "Remboursé",
    libere: "Libéré"
  };
  const cls = status === "reussi" ? "pill-green" : ["echec", "expire", "rembourse"].includes(status) ? "pill-red"
    : ["en_cours", "autorise"].includes(status) ? "pill-blue" : status === "libere" ? "pill-gray" : "pill-amber";
  return `<span class="pill ${cls}">${esc(labels[status] || status || "—")}</span>`;
}
function toast(message) {
  const el = $("toast");
  el.textContent = message;
  el.hidden = false;
  clearTimeout(toast._t);
  toast._t = setTimeout(() => { el.hidden = true; }, 3200);
}
async function call(name, payload) {
  try {
    return await httpsCallable(fns, name)(payload);
  } catch (error) {
    toast(error?.details?.message || error?.message || "Erreur serveur");
    throw error;
  }
}

/* ---------------------------- Chargement ---------------------------- */
async function fetchAll(name, orderField) {
  try {
    const ref = collection(db, name);
    const snap = await getDocs(orderField ? query(ref, orderBy(orderField, "desc")) : ref);
    return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
  } catch (error) {
    console.warn(`Collection ${name}:`, error);
    try {
      const snap = await getDocs(collection(db, name));
      return snap.docs.map((d) => ({ id: d.id, ...d.data() }));
    } catch (e) {
      console.warn(`Fallback ${name}:`, e);
      return [];
    }
  }
}

async function loadAll() {
  const [users, drivers, rides, payments, documents, tickets] = await Promise.all([
    fetchAll("users"), fetchAll("drivers"), fetchAll("rides", "dateDemande"),
    fetchAll("payments", "dateCreation"), fetchAll("documents"), fetchAll("support_tickets")
  ]);
  state.users = users;
  state.drivers = drivers;
  state.rides = rides;
  state.payments = payments;
  state.documents = documents;
  state.tickets = tickets;
  await loadRankings();
  state.loaded = true;
  renderAll();
}

async function loadRankings() {
  try {
    const token = state.adminToken || await auth.currentUser?.getIdToken();
    if (!token) return;
    const response = await fetch(`${BACKEND_URL}/adminGetDriverRankings`, {
      headers: { Authorization: `Bearer ${token}` }
    });
    if (!response.ok) throw new Error((await response.json()).error || "Erreur serveur");
    const data = await response.json();
    state.rankings = Array.isArray(data.rankings) ? data.rankings : [];
    state.rankingTiers = data.tiers || {};
    state.rankingAggregates = data.aggregates || null;
  } catch (error) {
    console.warn("Classement indisponible:", error);
    state.rankings = [];
    state.rankingTiers = {};
    state.rankingAggregates = null;
  }
}

function renderAll() {
  renderDashboard();
  renderDrivers();
  renderRanking();
  renderRides();
  renderPayments();
  renderUsers();
  renderTickets();
}

/* ---------------------------- Navigation ---------------------------- */
function goto(section) {
  document.querySelectorAll(".nav-item").forEach((b) => b.classList.toggle("active", b.dataset.section === section));
  document.querySelectorAll(".page").forEach((p) => p.classList.toggle("active", p.id === `section-${section}`));
  const navButton = document.querySelector(`.nav-item[data-section="${section}"]`);
  const [title, subtitle] = PAGE_META[section] || [navButton?.textContent?.trim() || "", ""];
  $("pageTitle").textContent = title;
  $("pageSubtitle").textContent = subtitle;
  closeSidebar();
}
function openSidebar() { $("sidebar").classList.add("open"); $("scrim").hidden = false; }
function closeSidebar() { $("sidebar").classList.remove("open"); $("scrim").hidden = true; }
function openDrawer(title, subtitle, html) {
  $("drawerTitle").textContent = title;
  $("drawerSubtitle").textContent = subtitle;
  $("drawerBody").innerHTML = html;
  $("drawer").hidden = false;
}
function closeDrawer() { $("drawer").hidden = true; }

/* ---------------------------- Dashboard ---------------------------- */
function renderDashboard() {
  const active = state.rides.filter((r) => ["en_attente", "programmee", "acceptee", "chauffeur_en_route", "arrivee", "en_cours"].includes(r.statut));
  const pending = state.drivers.filter((d) => d.statutProfil === "en_attente");
  const revenue = state.payments.filter((p) => p.statut === "reussi").reduce((sum, p) => sum + Number(p.montant || 0), 0);

  $("statUsers").textContent = state.users.length;
  $("statDrivers").textContent = state.drivers.length;
  $("statDriversPending").textContent = `${pending.length} en vérification`;
  $("statActiveRides").textContent = active.length;
  $("statRevenue").textContent = fmtAmount(revenue);

  $("dashPendingDrivers").innerHTML = pending.length ? pending.slice(0, 5).map((d) => `
    <div class="list-row">
      <div class="avatar">${esc(initials(d.nomComplet, userName(d.id)))}</div>
      <div class="grow"><div class="cell-main">${esc(d.nomComplet || userName(d.id))}</div>
        <div class="cell-sub">${esc(state.users.find((u) => u.id === d.id)?.telephone || "—")}</div></div>
      ${profilePill(d.statutProfil)}
      <button class="btn btn-soft btn-sm" data-driver="${esc(d.id)}">Vérifier</button>
    </div>`).join("") : `<div class="empty">Aucun chauffeur en attente</div>`;

  $("dashRides").innerHTML = state.rides.length ? state.rides.slice(0, 5).map((r) => `
    <div class="list-row">
      <div class="grow"><div class="cell-main">${esc(r.numeroCourse || `#${r.id.slice(0, 8)}`)}</div>
        <div class="cell-sub">${esc(userName(r.passagerId))} → ${esc(driverName(r.chauffeuseId))}</div></div>
      ${ridePill(r.statut)}
      <strong>${esc(fmtAmount(r.prixFinal ?? r.prixEstime))}</strong>
    </div>`).join("") : `<div class="empty">Aucune course</div>`;

  document.querySelectorAll("#dashPendingDrivers [data-driver]").forEach((b) => {
    b.addEventListener("click", () => openDriver(b.dataset.driver));
  });
}

/* ---------------------------- Chauffeurs ---------------------------- */
function renderDrivers() {
  const q = ($("driverSearch").value || "").toLowerCase().trim();
  const filter = $("driverFilter").value;
  const list = state.drivers.filter((d) => {
    const u = state.users.find((x) => x.id === d.id);
    const hay = `${d.nomComplet || ""} ${u?.email || ""} ${u?.telephone || ""}`.toLowerCase();
    return (!q || hay.includes(q)) && (filter === "all" || d.statutProfil === filter);
  });
  $("driverCount").textContent = `${list.length} chauffeur(s)`;
  $("driversList").innerHTML = list.length ? list.map((d) => {
    const u = state.users.find((x) => x.id === d.id);
    const docs = state.documents.filter((x) => x.driverId === d.id);
    const valid = docs.filter((x) => x.statut === "valide").length;
    return `<article class="card">
      <div class="card-top">
        <div class="avatar">${esc(initials(d.nomComplet, u?.email))}</div>
        <div style="flex:1"><div class="card-title">${esc(d.nomComplet || userName(d.id))}</div>
          <div class="cell-sub">${esc(u?.telephone || "Téléphone non renseigné")}</div></div>
        ${profilePill(d.statutProfil)}
      </div>
      <div class="section-title">Documents</div>
      <div class="cell-sub">${valid}/${docs.length} validé(s) · le profil est validé seulement si tous les documents le sont</div>
      <div class="card-actions">
        <button class="btn btn-primary btn-sm" data-open="${esc(d.id)}">Ouvrir le dossier</button>
        ${docs.some((x) => x.statut === "en_attente") ? `<button class="btn btn-success btn-sm" data-approve-all="${esc(d.id)}">Tout valider</button>` : ""}
      </div>
    </article>`;
  }).join("") : `<div class="empty">Aucun chauffeur pour ce filtre</div>`;

  document.querySelectorAll("#driversList [data-open]").forEach((b) => b.addEventListener("click", () => openDriver(b.dataset.open)));
  document.querySelectorAll("#driversList [data-approve-all]").forEach((b) => b.addEventListener("click", () => approveAll(b.dataset.approveAll)));
}

async function approveAll(driverId) {
  const pending = state.documents.filter((d) => d.driverId === driverId && d.statut === "en_attente");
  if (!pending.length) return toast("Aucun document en attente");
  let ok = 0;
  for (const docItem of pending) {
    try {
      await call("adminReviewDocument", { docId: docItem.id, statut: "valide", commentaire: "" });
      ok++;
    } catch (_) { /* toast déjà affiché */ }
  }
  toast(`${ok}/${pending.length} document(s) validé(s)`);
  await loadAll();
  openDriver(driverId);
}

async function openDriver(driverId) {
  const d = state.drivers.find((x) => x.id === driverId);
  if (!d) return;
  const u = state.users.find((x) => x.id === driverId);
  const docs = state.documents.filter((x) => x.driverId === driverId);
  const approved = d.statutProfil === "valide";

  const docRows = docs.length ? docs.map((docItem) => `
    <div class="doc-row">
      <div class="grow"><div class="cell-main">${esc(DOC_LABELS[docItem.type] || docItem.type || "Document")}</div>
        <div class="cell-sub">${esc(fmtDate(docItem.dateUpload))}${docItem.commentaireAdmin ? ` · ${esc(docItem.commentaireAdmin)}` : ""}</div></div>
      ${docPill(docItem.statut)}
      ${docItem.url ? `<a class="btn btn-ghost btn-sm" href="${esc(docItem.url)}" target="_blank" rel="noopener">Ouvrir</a>` : ""}
      ${docItem.statut === "en_attente" ? `
        <button class="btn btn-success btn-sm" data-doc="${esc(docItem.id)}" data-status="valide">Valider</button>
        <button class="btn btn-danger btn-sm" data-doc="${esc(docItem.id)}" data-status="refuse">Refuser</button>
        <button class="btn btn-warning btn-sm" data-doc="${esc(docItem.id)}" data-status="document_complementaire_demande">Complément</button>` : ""}
    </div>`).join("") : `<div class="empty">Aucun document envoyé</div>`;

  openDriver._id = driverId;
  openDrawer(
    d.nomComplet || userName(driverId),
    `${u?.email || "—"} · ${u?.telephone || "téléphone non renseigné"}`,
    `<div class="card">
      <div class="card-top"><div class="avatar">${esc(initials(d.nomComplet, u?.email))}</div>
        <div style="flex:1"><div class="card-title">Statut du profil</div><div class="cell-sub">${esc(fmtDate(d.dateValidationProfil))}</div></div>
        ${profilePill(d.statutProfil)}</div>
      <div class="section-title">Règle de validation</div>
      <div class="alert ${approved ? "alert-success" : "alert-error"}">
        ${approved ? "Profil approuvé : tous les documents envoyés sont validés." : "Le profil reste en vérification tant que tous les documents envoyés ne sont pas validés."}
      </div>
      <div class="section-title">Véhicule & activité</div>
      <div class="cell-sub">${esc(d.marqueVehicule || d.vehiculeActuelId || "Véhicule non renseigné")} · ${Number(d.nombreCourses || 0)} course(s)</div>
    </div>
    <div class="section-title">Documents du chauffeur (${docs.length})</div>
    <div id="docRows">${docRows}</div>`
  );

  document.querySelectorAll("#docRows [data-doc]").forEach((b) => {
    b.addEventListener("click", async () => {
      try {
        let commentaire = "";
        if (b.dataset.status !== "valide") {
          commentaire = window.prompt("Commentaire pour le chauffeur :", "") || "";
        }
        await call("adminReviewDocument", {
          docId: b.dataset.doc, statut: b.dataset.status, commentaire
        });
        toast("Décision enregistrée — profil recalculé");
        await loadAll();
        await openDriver(driverId);
      } catch (_) { /* toast */ }
    });
  });
}

const DOC_LABELS = {
  carte_identite: "Carte d’identité", piece_identite: "Pièce d’identité",
  permis: "Permis de conduire", photo: "Photo", photo_identite: "Photo d’identité",
  assurance: "Assurance", carte_grise: "Carte grise", casier: "Casier judiciaire",
  justificatif_domicile: "Justificatif de domicile", medical: "Visite médicale",
  carte_pro_vtc: "Carte professionnelle VTC", rib: "RIB", kbis_siret: "KBIS / SIRET"
};
function docPill(status) {
  const cls = status === "valide" ? "pill-green" : status === "refuse" ? "pill-red"
    : status === "document_complementaire_demande" ? "pill-blue" : "pill-amber";
  const label = { valide: "Validé", refuse: "Refusé", en_attente: "En attente", document_complementaire_demande: "Complément demandé" }[status] || status;
  return `<span class="pill ${cls}">${esc(label)}</span>`;
}

/* ---------------------------- Classement ---------------------------- */
const TIER_ORDER = ["premium", "gold", "classic"];

function tierBadge(tier, label) {
  return `<span class="tier-badge tier-${esc(tier)}"><i class="tier-gem"></i>${esc(label || tier)}</span>`;
}

function starsDisplay(average, count) {
  if (!Number(count)) return `<span class="stars-display stars-empty" aria-label="Aucun avis">—</span>`;
  const value = Math.min(5, Math.max(0, Number(average || 0)));
  const full = Math.min(5, Math.round(value));
  return `<span class="stars-display" aria-label="${value.toFixed(1)} sur 5">${"★".repeat(full)}${"☆".repeat(5 - full)}</span>`;
}

function tierProgress(row) {
  const tiers = state.rankingTiers || {};
  if (row.tier === "premium") return { pct: 100, label: "Palier Premium atteint" };
  const nextKey = row.tier === "gold" ? "premium" : "gold";
  const next = tiers[nextKey] || { minReviews: nextKey === "premium" ? 10 : 5, label: nextKey === "premium" ? "Premium" : "Gold" };
  const base = row.tier === "gold" ? Number((tiers.gold || {}).minReviews || 5) : 0;
  const target = Number(next.minReviews || base + 5);
  const pct = target > base ? Math.round(((Number(row.nombreAvis || 0) - base) / (target - base)) * 100) : 100;
  return {
    pct: Math.max(0, Math.min(100, pct)),
    label: `${Math.max(0, target - Number(row.nombreAvis || 0))} avis vers ${next.label || "le palier supérieur"}`,
  };
}

function renderRanking() {
  const list = state.rankings || [];
  const rated = list.filter((row) => Number(row.nombreAvis) > 0);
  const sum = (key) => list.reduce((acc, row) => acc + Number(row[key] || 0), 0);
  const agg = state.rankingAggregates || {
    chauffeuses: list.length, avis: sum("nombreAvis"), courses: sum("nombreCourses"),
    gains: sum("gainsTotaux"), primes: sum("primeMensuelle"),
  };

  $("rankingStats").innerHTML = [
    { label: "Chauffeuses classées", value: agg.chauffeuses, foot: "profils suivis", icon: "crew" },
    { label: "Avis clients", value: agg.avis, foot: "notes prises en compte", icon: "star" },
    { label: "Courses terminées", value: agg.courses, foot: "trajets realisés", icon: "route" },
    { label: "Gains cumulés", value: fmtAmount(agg.gains), foot: "montants capturés", icon: "wallet" },
    { label: "Primes indicatives", value: fmtAmount(agg.primes), foot: "barème mensuel", icon: "crown" },
  ].map((card) => `
    <article class="stat-card ranking-stat stat-${card.icon}">
      <span class="stat-icon" aria-hidden="true"></span>
      <div class="stat-label">${esc(card.label)}</div>
      <div class="stat-value">${esc(card.value)}</div>
      <div class="stat-foot">${esc(card.foot)}</div>
    </article>`).join("");

  const tiers = state.rankingTiers || {};
  $("rankingTiers").innerHTML = TIER_ORDER.filter((key) => tiers[key]).map((key, index) => {
    const tier = tiers[key];
    const requirement = key === "classic"
      ? "Moins de 5 avis ou note inférieure à 4,2"
      : `${Number(tier.min).toFixed(1).replace(".", ",")}/5 et au moins ${tier.minReviews} avis`;
    return `
      <article class="tier-card tier-card-${key}">
        <div class="tier-card-index">0${index + 1}</div>
        ${tierBadge(key, tier.label)}
        <div class="tier-card-rule">${esc(requirement)}</div>
        <div class="tier-card-bonus">${tier.bonus ? esc(fmtAmount(tier.bonus)) : "—"}</div>
        <div class="tier-card-foot">${tier.bonus ? "prime mensuelle indicative" : "sans prime"}</div>
      </article>`;
  }).join("");

  $("rankingPodium").innerHTML = rated.length ? rated.slice(0, 3).map((row, i) => {
    const place = i + 1;
    const progress = tierProgress(row);
    return `
      <article class="podium-card place-${place}">
        <div class="podium-crown" aria-hidden="true"></div>
        <div class="podium-medal"><span>${place}</span></div>
        <div class="podium-avatar">${esc(initials(row.name))}</div>
        <h3 class="podium-name">${esc(row.name)}</h3>
        <div class="podium-score">${Number(row.noteMoyenne).toFixed(1)}<small>/5</small></div>
        <div class="podium-stars">${starsDisplay(row.noteMoyenne, row.nombreAvis)}</div>
        <div class="podium-meta">${row.nombreAvis} avis · ${row.nombreCourses} courses</div>
        <div class="podium-gains">${esc(fmtAmount(row.gainsTotaux))} gagnés</div>
        <div class="podium-tier">${tierBadge(row.tier, row.tierLabel)}</div>
        <div class="progress-track"><span style="--progress:${progress.pct}%"></span></div>
        <div class="progress-label">${esc(progress.label)}</div>
        <div class="podium-base">base ${place}</div>
      </article>`;
  }).join("") : `
    <div class="ranking-empty">
      <span class="ranking-empty-icon" aria-hidden="true"></span>
      <strong>Le podium attend ses premières étoiles</strong>
      <span>Les chauffeuses apparaîtront ici dès qu’un client aura laissé un avis.</span>
    </div>`;

  $("rankingBody").innerHTML = list.length ? list.map((row, i) => {
    const progress = tierProgress(row);
    return `
      <tr class="rank-row-${esc(row.tier)}">
        <td data-label="Rang"><span class="rank-number">${i + 1}</span></td>
        <td data-label="Chauffeuse">
          <div class="rank-driver"><span class="rank-avatar">${esc(initials(row.name))}</span><span>${esc(row.name)}</span></div>
        </td>
        <td data-label="Note"><strong>${Number(row.noteMoyenne).toFixed(1)}</strong> ${starsDisplay(row.noteMoyenne, row.nombreAvis)}</td>
        <td data-label="Avis">${row.nombreAvis}</td>
        <td data-label="Classe">${tierBadge(row.tier, row.tierLabel)}</td>
        <td data-label="Courses">${row.nombreCourses}</td>
        <td data-label="Gains">${esc(fmtAmount(row.gainsTotaux))}</td>
        <td data-label="Prime"><span class="rank-bonus">${row.primeMensuelle ? esc(fmtAmount(row.primeMensuelle)) : "—"}</span><span class="rank-progress" style="--progress:${progress.pct}%"></span></td>
      </tr>`;
  }).join("") : `<tr><td colspan="8" class="empty">Aucune chauffeuse classée</td></tr>`;
}

/* ---------------------------- Courses ---------------------------- */
const ACTIVE_RIDES = ["en_attente", "programmee", "acceptee", "chauffeur_en_route", "arrivee", "en_cours"];
function renderRides() {
  const q = ($("rideSearch").value || "").toLowerCase().trim();
  const filter = $("rideFilter").value;
  const list = state.rides.filter((r) => {
    const hay = `${r.numeroCourse || ""} ${userName(r.passagerId)} ${driverName(r.chauffeuseId)} ${r.depart?.adresse || ""} ${r.arrivee?.adresse || ""}`.toLowerCase();
    const okFilter = filter === "all" || (filter === "active" && ACTIVE_RIDES.includes(r.statut))
      || (filter === "terminee" && r.statut === "terminee")
      || (filter === "history" && ["terminee", "annulee"].includes(r.statut));
    return (!q || hay.includes(q)) && okFilter;
  });
  $("rideCount").textContent = `${list.length} course(s)`;
  $("ridesBody").innerHTML = list.length ? list.map((r) => `
    <tr>
      <td data-label="Course"><div class="cell-main">${esc(r.numeroCourse || `#${r.id.slice(0, 8)}`)}</div></td>
      <td data-label="Client">${esc(userName(r.passagerId))}</td>
      <td data-label="Chauffeuse">${esc(driverName(r.chauffeuseId))}</td>
      <td data-label="Trajet"><div>${esc(r.depart?.adresse || "Départ")} → ${esc(r.arrivee?.adresse || "Arrivée")}</div>
        <div class="cell-sub">${Number(r.distanceKm || 0).toFixed(1)} km</div></td>
      <td data-label="Montant"><strong>${esc(fmtAmount(r.prixFinal ?? r.prixEstime))}</strong></td>
      <td data-label="Statut">${ridePill(r.statut)}</td>
      <td data-label="Date">${esc(fmtDate(r.dateDemande))}</td>
    </tr>`).join("") : `<tr><td colspan="7"><div class="empty">Aucune course pour ce filtre</div></td></tr>`;
}

/* ---------------------------- Paiements ---------------------------- */
function renderPayments() {
  const q = ($("paymentSearch").value || "").toLowerCase().trim();
  const list = state.payments.filter((p) => `${p.id} ${p.transactionId || ""} ${p.provider || ""} ${p.methode || ""} ${userName(p.passagerId)}`.toLowerCase().includes(q));
  $("paymentCount").textContent = `${list.length} paiement(s)`;
  $("paymentsBody").innerHTML = list.length ? list.map((p) => `
    <tr>
      <td data-label="Référence"><div class="cell-main">${esc(p.transactionId || p.id.slice(0, 10))}</div>
        <div class="cell-sub">${esc(p.providerReference || p.idempotencyKey || "")}</div></td>
      <td data-label="Course">${esc(p.rideId ? p.rideId.slice(0, 10) : "—")}</td>
      <td data-label="Méthode">${esc(p.provider ? p.provider.toUpperCase() : p.methode || "—")}</td>
      <td data-label="Montant"><strong>${esc(fmtAmount(p.montant))}</strong>
        <div class="cell-sub">chauffeur ${esc(fmtAmount(p.montantChauffeur))}</div></td>
      <td data-label="Statut">${paymentPill(p.statut)}</td>
      <td data-label="Date">${esc(fmtDate(p.dateCreation))}</td>
    </tr>`).join("") : `<tr><td colspan="6"><div class="empty">Aucun paiement</div></td></tr>`;
}

/* ---------------------------- Utilisateurs ---------------------------- */
function renderUsers() {
  const q = ($("userSearch").value || "").toLowerCase().trim();
  const filter = $("userFilter").value;
  const list = state.users.filter((u) => {
    const hay = `${u.prenom || ""} ${u.nom || ""} ${u.email || ""} ${u.telephone || ""}`.toLowerCase();
    return (!q || hay.includes(q)) && (filter === "all" || (filter === "bloque" ? u.statut === "bloque" : u.role === filter));
  });
  $("userCount").textContent = `${list.length} utilisateur(s)`;
  $("usersBody").innerHTML = list.length ? list.map((u) => {
    const blocked = u.statut === "bloque";
    const roleLabel = { passenger: "Client", driver: "Chauffeur", admin: "Admin" }[u.role] || u.role || "Client";
    return `<tr>
      <td data-label="Utilisateur"><div class="cell-main">${esc([u.prenom, u.nom].filter(Boolean).join(" ") || "Sans nom")}</div>
        <div class="cell-sub">${esc(u.email || "")}</div></td>
      <td data-label="Rôle"><span class="pill pill-gray">${esc(roleLabel)}</span></td>
      <td data-label="Téléphone">${esc(u.telephone || "—")}</td>
      <td data-label="Statut"><span class="pill ${blocked ? "pill-red" : "pill-green"}">${blocked ? "Bloqué" : "Actif"}</span></td>
      <td data-label="Vérifié">${u.estVerifiee ? "Oui" : "Non"}</td>
      <td data-label="Actions"><div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end">
        <button class="btn ${blocked ? "btn-success" : "btn-warning"} btn-sm" data-status="${esc(u.id)}" data-value="${blocked ? "actif" : "bloque"}">${blocked ? "Activer" : "Bloquer"}</button>
        <button class="btn btn-danger btn-sm" data-delete="${esc(u.id)}">Supprimer</button>
      </div></td>
    </tr>`;
  }).join("") : `<tr><td colspan="6"><div class="empty">Aucun utilisateur</div></td></tr>`;

  document.querySelectorAll("#usersBody [data-status]").forEach((b) => b.addEventListener("click", async () => {
    try {
      await call("adminSetUserStatus", { userId: b.dataset.status, statut: b.dataset.value });
      toast(b.dataset.value === "bloque" ? "Compte bloqué" : "Compte activé");
      await loadAll();
    } catch (_) { /* toast */ }
  }));
  document.querySelectorAll("#usersBody [data-delete]").forEach((b) => b.addEventListener("click", async () => {
    if (!window.confirm("Supprimer définitivement cet utilisateur et ses données ?")) return;
    try {
      await call("adminDeleteUser", { userId: b.dataset.delete });
      toast("Utilisateur supprimé");
      await loadAll();
    } catch (_) { /* toast */ }
  }));
}

/* ---------------------------- Support / chat ---------------------------- */
function renderTickets() {
  const q = ($("ticketSearch").value || "").toLowerCase().trim();
  const filter = $("ticketFilter").value;
  const list = state.tickets.filter((t) => {
    const hay = `${t.sujet || ""} ${t.message || ""} ${t.userName || userName(t.userId)}`.toLowerCase();
    return (!q || hay.includes(q)) && (filter === "all" || t.statut === filter);
  });
  $("ticketCount").textContent = `${list.length} ticket(s)`;
  $("ticketsList").innerHTML = list.length ? list.map((t) => {
    const msgs = Array.isArray(t.messages) ? t.messages : [];
    const last = msgs[msgs.length - 1]?.message || t.message || "";
    const pill = t.statut === "resolu" ? "pill-green" : t.statut === "en_cours" ? "pill-blue" : "pill-amber";
    return `<div class="list-row">
      <div class="avatar">${esc(initials(t.userName || userName(t.userId), ""))}</div>
      <div class="grow"><div class="cell-main">${esc(t.sujet || "Sans sujet")}</div>
        <div class="cell-sub">${esc(userName(t.userId))} · ${esc(last)}</div></div>
      <span class="pill ${pill}">${esc(t.statut || "nouveau")}</span>
      <span class="cell-sub">${esc(fmtDate(t.updatedAt || t.createdAt))}</span>
      <button class="btn btn-primary btn-sm" data-ticket="${esc(t.id)}">Ouvrir le chat</button>
    </div>`;
  }).join("") : `<div class="empty">Aucune réclamation</div>`;

  document.querySelectorAll("#ticketsList [data-ticket]").forEach((b) => b.addEventListener("click", () => openTicket(b.dataset.ticket)));
}

async function openTicket(ticketId) {
  const t = state.tickets.find((x) => x.id === ticketId);
  if (!t) return;
  const msgs = Array.isArray(t.messages) ? t.messages : [];
  const bubbles = msgs.map((m) => {
    const mine = m.authorRole === "admin";
    return `<div class="bubble ${mine ? "me" : "them"}">${esc(m.message)}<small>${esc(m.authorRole || "utilisateur")} · ${esc(fmtDate(m.date))}</small></div>`;
  }).join("");

  openDrawer(
    t.sujet || "Réclamation",
    `${userName(t.userId)} · ${fmtDate(t.createdAt)}`,
    `<div class="card">
      <div class="cell-main">${esc(t.categorie || "Autre")}</div>
      <div class="cell-sub" style="margin-top:6px">${esc(t.message || "")}</div>
    </div>
    <div class="section-title">Conversation</div>
    <div class="chat-thread" id="chatThread">${bubbles || `<div class="empty">Aucun message pour le moment</div>`}</div>
    <form class="chat-form" id="chatForm">
      <input id="chatInput" placeholder="Écrire une réponse…" autocomplete="off" required />
      <button class="btn btn-primary" type="submit">Envoyer</button>
    </form>
    <div class="card-actions">
      <button class="btn btn-success btn-sm" id="resolveTicket">Marquer résolu</button>
    </div>`
  );

  $("chatThread").scrollTop = $("chatThread").scrollHeight;
  $("chatForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const input = $("chatInput");
    const message = input.value.trim();
    if (!message) return;
    input.disabled = true;
    try {
      await call("adminReplyTicket", { ticketId, message, statut: "en_cours" });
      input.value = "";
      toast("Réponse envoyée");
      await loadAll();
      await openTicket(ticketId);
    } catch (_) { input.disabled = false; }
  });
  $("resolveTicket").addEventListener("click", async () => {
    try {
      await call("adminResolveTicket", { ticketId });
      toast("Ticket résolu");
      await loadAll();
      await openTicket(ticketId);
    } catch (_) { /* toast */ }
  });
}

/* ---------------------------- Auth & init ---------------------------- */
function showLogin(message) {
  $("appView").hidden = true;
  $("loginView").hidden = false;
  if (message) { $('loginError').textContent = message; $('loginError').hidden = false; }
}
function showApp(user) {
  $("loginView").hidden = true;
  $("appView").hidden = false;
  $("adminEmail").textContent = user.email || state.adminId;
  loadAll().catch((e) => toast("Chargement impossible : " + e.message));
}

onAuthStateChanged(auth, async (user) => {
  if (!user) { showLogin(); return; }
  try {
    const snap = await getDoc(doc(db, "users", user.uid));
    const role = snap.exists() ? snap.data().role : null;
    if (role !== "admin") {
      await signOut(auth);
      showLogin("Ce compte n’a pas les droits administrateur.");
      return;
    }
    state.adminId = user.uid;
    state.adminToken = await user.getIdToken();
    showApp(user);
  } catch (e) {
    await signOut(auth);
    showLogin("Vérification du rôle impossible : " + e.message);
  }
});

$("loginForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const email = $("loginEmail").value.trim();
  const password = $("loginPassword").value;
  $("loginError").hidden = true;
  $("loginSubmit").disabled = true;
  try {
    await signInWithEmailAndPassword(auth, email, password);
  } catch (error) {
    const messages = {
      "auth/invalid-credential": "E-mail ou mot de passe incorrect.",
      "auth/user-disabled": "Ce compte est bloqué. Contactez un administrateur.",
      "auth/too-many-requests": "Trop de tentatives. Réessayez plus tard."
    };
    $("loginError").textContent = messages[error.code] || error.message;
    $("loginError").hidden = false;
    $("loginSubmit").disabled = false;
  }
});

$("logoutBtn").addEventListener("click", async () => {
  await signOut(auth);
  closeDrawer();
  showLogin();
});
$("menuBtn").addEventListener("click", openSidebar);
$("scrim").addEventListener("click", closeSidebar);
$("drawerClose").addEventListener("click", closeDrawer);
$("refreshBtn").addEventListener("click", () => loadAll().then(() => toast("Données à jour")));
document.querySelectorAll(".nav-item").forEach((b) => b.addEventListener("click", () => goto(b.dataset.section)));
document.querySelectorAll("[data-goto]").forEach((b) => b.addEventListener("click", () => goto(b.dataset.goto)));

["driverSearch", "driverFilter", "rideSearch", "rideFilter", "paymentSearch", "userSearch", "userFilter", "ticketSearch", "ticketFilter"]
  .forEach((id) => $(id).addEventListener("input", renderAll));
