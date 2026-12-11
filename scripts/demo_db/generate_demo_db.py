#!/usr/bin/env python3
"""Generate a fake but coherent demo.db for CuentaConMigo (Room schema v18).

Rows mirror what the real use cases write (see README). Stdlib only.
Usage: python scripts/demo_db/generate_demo_db.py --out demo.db
"""
import argparse
import json
import random
import re
import sqlite3
import uuid
from datetime import date, datetime, timedelta, timezone
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
SCHEMA = REPO / "app/schemas/com.example.cuentaconmigo.core.db.AppDatabase/18.json"
BOGOTA = timezone(timedelta(hours=-5))
START, END = date(2026, 9, 1), date(2026, 12, 6)  # "today" is 2026-12-07
rng = random.Random(42)
rng_uuid = random.Random(4242)  # deterministic group ids


def pesos(n):
    """COP pesos -> centavos (the app stores Long centavos)."""
    return int(round(n)) * 100


def epoch_day(d):
    return d.toordinal() - date(1970, 1, 1).toordinal()


def millis(d, hour=12, minute=0):
    """Local (America/Bogota) time -> epoch millis; noon avoids day shifts."""
    return int(datetime(d.year, d.month, d.day, hour, minute, tzinfo=BOGOTA).timestamp() * 1000)


def new_group_id():
    return str(uuid.UUID(int=rng_uuid.getrandbits(128), version=4))


def build_schema(con):
    db = json.loads(SCHEMA.read_text(encoding="utf-8"))["database"]
    for ent in db["entities"]:
        con.execute(ent["createSql"].replace("${TABLE_NAME}", ent["tableName"]))
        for idx in ent.get("indices", []):
            con.execute(idx["createSql"].replace("${TABLE_NAME}", ent["tableName"]))
    for view in db.get("views", []):
        con.execute(view["createSql"].replace("${VIEW_NAME}", view["viewName"]))
    for q in db["setupQueries"]:
        con.execute(q)
    con.execute(f"PRAGMA user_version = {db['version']}")
    return db


class Demo:
    """Inserts rows exactly like the app's repositories/use cases do."""

    def __init__(self, con):
        self.con = con
        self.uid = None
        self.balance = {}  # depositAccountId -> centavos (non-negative guard)

    def ins(self, table, **cols):
        keys = ",".join(f"`{k}`" for k in cols)
        marks = ",".join("?" * len(cols))
        cur = self.con.execute(f"INSERT INTO {table} ({keys}) VALUES ({marks})", list(cols.values()))
        return cur.lastrowid

    # --- accounts ---
    def deposit(self, name):
        i = self.ins("deposit_accounts", userId=self.uid, name=name)
        self.balance[i] = 0
        return i

    def dest(self, name, typ="expense", default=False, subtype=None, parent=None):
        return self.ins("destination_accounts", userId=self.uid, name=name, type=typ,
                        isDefault=int(default), investmentSubtype=subtype,
                        parentAccountId=parent, assetInitialValue=0)

    # --- transactions (transactions table; date = epoch day) ---
    def tx(self, typ, amount, d, deposit_id=None, dest_id=None, desc=None, group=None):
        if deposit_id is not None:
            self.balance[deposit_id] += amount if typ == "INCOME" else -amount
            assert self.balance[deposit_id] >= 0, f"negative balance on account {deposit_id} at {d}"
        return self.ins("transactions", userId=self.uid, depositAccountId=deposit_id,
                        destinationAccountId=dest_id, type=typ, amount=amount,
                        date=epoch_day(d), description=desc, transferGroupId=group)

    def can_afford(self, deposit_id, amount):
        return self.balance[deposit_id] >= amount

    def transfer(self, src, dst, amount, d, desc):
        # InsertTransfer: EXPENSE leg then INCOME leg sharing a transferGroupId
        g = new_group_id()
        self.tx("EXPENSE", amount, d, src, None, desc, g)
        self.tx("INCOME", amount, d, dst, None, desc, g)


def generate(out):
    out = Path(out)
    out.parent.mkdir(parents=True, exist_ok=True)
    for suffix in ("", "-wal", "-shm", "-journal"):
        Path(str(out) + suffix).unlink(missing_ok=True)

    con = sqlite3.connect(out)
    con.execute("PRAGMA foreign_keys = ON")
    build_schema(con)
    D = Demo(con)

    # --- user + accounts ---
    D.uid = D.ins("users", name="Demo")
    banco = D.deposit("Bancolombia Ahorros")
    efectivo = D.deposit("Efectivo")
    nequi = D.deposit("Nequi")

    # Default seed (SeedDefaultAccountsUseCase), same order
    necesidades = D.dest("Necesidades Básicas", default=True)
    juegos = D.dest("Juegos y Diversión", default=True)
    ahorros = D.dest("Ahorros a Largo Plazo para gastar", "savings", default=True)
    donativos = D.dest("Donativos", default=True)
    inversiones = D.dest("Inversiones", "investment", default=True)
    intereses = D.dest("Pago de Intereses", default=True)
    # User-created expense categories
    mercado = D.dest("Mercado")
    arriendo = D.dest("Arriendo")
    transporte = D.dest("Transporte")
    restaurantes = D.dest("Restaurantes")
    servicios = D.dest("Servicios Públicos")
    salud = D.dest("Salud")
    ropa = D.dest("Ropa")
    # Created lazily by RegisterLoanGivenUseCase.getOrCreateLoansGivenAccount
    prestamos = D.dest("Préstamos Otorgados", default=True)
    # Sub-accounts (savings: type savings + parent; investment: subtype liquid + parent)
    cdt = D.dest("CDT Bancolombia", "savings", parent=ahorros)
    fondo = D.dest("Fondo Fiducuenta", "investment", subtype="liquid", parent=inversiones)

    # --- scheduled events: date -> list of callables, run in order ---
    sched = {}

    def at(d, fn):
        sched.setdefault(d, []).append(fn)

    def ymd(m, day):
        return date(2026, m, day)

    # Opening balances
    at(ymd(9, 1), lambda: D.tx("INCOME", pesos(800_000), ymd(9, 1), banco, None, "Saldo inicial"))
    at(ymd(9, 1), lambda: D.tx("INCOME", pesos(250_000), ymd(9, 1), efectivo, None, "Saldo inicial"))
    at(ymd(9, 1), lambda: D.tx("INCOME", pesos(120_000), ymd(9, 1), nequi, None, "Saldo inicial"))

    for m in (9, 10, 11, 12):
        at(ymd(m, 1), lambda m=m: D.tx("INCOME", pesos(4_800_000), ymd(m, 1), banco, None, "Salario " + ["", "", "", "", "", "", "", "", "", "septiembre", "octubre", "noviembre", "diciembre"][m]))
        at(ymd(m, 2), lambda m=m: D.transfer(banco, nequi, pesos(300_000), ymd(m, 2), "Recarga Nequi"))
        at(ymd(m, 3), lambda m=m: D.transfer(banco, efectivo, pesos(250_000), ymd(m, 3), "Retiro cajero"))
        at(ymd(m, 5), lambda m=m: D.tx("EXPENSE", pesos(1_100_000), ymd(m, 5), banco, arriendo, "Arriendo apartamento"))
        at(ymd(m, 6), lambda m=m: D.tx("EXPENSE", pesos(rng.randint(128, 165) * 1000), ymd(m, 6), banco, servicios, "Energía Enel"))
        if m < 12:
            at(ymd(m, 8), lambda m=m: D.tx("EXPENSE", pesos(rng.randint(60, 82) * 1000), ymd(m, 8), banco, servicios, "Acueducto"))
            at(ymd(m, 10), lambda m=m: D.tx("EXPENSE", pesos(89_900), ymd(m, 10), banco, servicios, "Internet Claro"))
            at(ymd(m, 12), lambda m=m: D.tx("EXPENSE", pesos(55_000), ymd(m, 12), banco, servicios, "Plan celular"))
            at(ymd(m, 12), lambda m=m: D.tx("EXPENSE", pesos(38_900), ymd(m, 12), banco, juegos, "Netflix"))
            at(ymd(m, 14), lambda m=m: D.tx("EXPENSE", pesos(16_900), ymd(m, 14), banco, juegos, "Spotify"))
            at(ymd(m, 9), lambda m=m: D.tx("EXPENSE", pesos(89_900), ymd(m, 9), banco, salud, "Gimnasio Smart Fit"))

    # Freelance income
    at(ymd(10, 12), lambda: D.tx("INCOME", pesos(1_200_000), ymd(10, 12), banco, None, "Freelance: diseño landing page"))
    at(ymd(11, 20), lambda: D.tx("INCOME", pesos(900_000), ymd(11, 20), banco, None, "Freelance: mantenimiento app móvil"))
    at(ymd(12, 3), lambda: D.tx("INCOME", pesos(650_000), ymd(12, 3), nequi, None, "Freelance: consultoría"))

    # One-off bigger expenses
    at(ymd(10, 8), lambda: D.tx("EXPENSE", pesos(459_900), ymd(10, 8), banco, juegos, "Mercado Libre: audífonos Sony"))
    at(ymd(11, 13), lambda: D.tx("EXPENSE", pesos(486_000), ymd(11, 13), banco, transporte, "Avianca: tiquetes Medellín"))
    at(ymd(11, 14), lambda: D.tx("EXPENSE", pesos(620_000), ymd(11, 14), banco, juegos, "Hotel y paseo en Medellín"))
    at(ymd(12, 5), lambda: D.tx("EXPENSE", pesos(380_000), ymd(12, 5), banco, ropa, "Regalos de navidad"))

    # Donations
    at(ymd(10, 18), lambda: D.tx("EXPENSE", pesos(50_000), ymd(10, 18), nequi, donativos, "Donación Fundación Banco de Alimentos"))
    at(ymd(12, 4), lambda: D.tx("EXPENSE", pesos(40_000), ymd(12, 4), nequi, donativos, "Aporte navidad niños"))

    # Savings sub-account (CDT): deposit = EXPENSE tx to the sub-account,
    # yield = savings_movements YIELD, withdrawal = INCOME tx + WITHDRAWAL movement sharing a groupId
    def savings_mov(amount, d, desc, typ, group=None):
        D.ins("savings_movements", userId=D.uid, subAccountId=cdt, amount=amount,
              date=epoch_day(d), description=desc, groupId=group, type=typ)

    for m in (10, 11, 12):
        at(ymd(m, 1), lambda m=m: D.tx("EXPENSE", pesos(300_000), ymd(m, 1), banco, cdt, "Aporte CDT Bancolombia"))
    at(ymd(10, 30), lambda: savings_mov(pesos(9_800), ymd(10, 30), "Rendimientos CDT octubre", "YIELD"))
    at(ymd(11, 30), lambda: savings_mov(pesos(12_300), ymd(11, 30), "Rendimientos CDT noviembre", "YIELD"))

    def savings_withdraw():
        g = new_group_id()
        d = ymd(11, 25)
        D.tx("INCOME", pesos(200_000), d, efectivo, None, "Retiro de CDT Bancolombia", g)
        savings_mov(-pesos(200_000), d, "Retiro de CDT Bancolombia", "WITHDRAWAL", g)
    at(ymd(11, 25), savings_withdraw)

    # Liquid investment: deposits are EXPENSE txs to the sub-account; fluctuations are signed
    def fluct(amount, d, desc):
        D.ins("investment_fluctuations", userId=D.uid, destinationAccountId=fondo,
              amount=amount, date=epoch_day(d), description=desc, withdrawalGroupId=None)

    for m in (10, 11, 12):
        at(ymd(m, 2), lambda m=m: D.tx("EXPENSE", pesos(250_000), ymd(m, 2), banco, fondo, "Aporte Fondo Fiducuenta"))
    at(ymd(10, 31), lambda: fluct(pesos(6_300), ymd(10, 31), "Valorización octubre"))
    at(ymd(11, 30), lambda: fluct(pesos(9_100), ymd(11, 30), "Valorización noviembre"))
    at(ymd(12, 5), lambda: fluct(-pesos(2_400), ymd(12, 5), "Ajuste de mercado"))

    # --- simple debts ---
    # Loan given (RegisterLoanGivenUseCase / RegisterLoanGivenInterestUseCase / RegisterLoanCollectionUseCase)
    loan_given = D.ins("simple_debts", userId=D.uid, name="Préstamo a Carlos (hermano)",
                       description="Para el arreglo de la moto", createdAt=millis(ymd(9, 18)),
                       isActive=1, kind="GIVEN")

    def debt_tx(debt, typ, amount, d, desc, deposit_id=None, linked=None):
        D.ins("simple_debt_transactions", debtId=debt, userId=D.uid, type=typ, amount=amount,
              description=desc, date=millis(d), depositAccountId=deposit_id, linkedTransactionId=linked)

    def loan_given_out():
        d = ymd(9, 18)
        desc = "Préstamo otorgado: Préstamo a Carlos (hermano)"
        t = D.tx("EXPENSE", pesos(800_000), d, banco, prestamos, desc)
        debt_tx(loan_given, "LOAN_GIVEN", pesos(800_000), d, desc, banco, t)
    at(ymd(9, 18), loan_given_out)
    # Interest on a given loan: no Transaction, no deposit account
    at(ymd(10, 18), lambda: debt_tx(loan_given, "INTEREST", pesos(20_000), ymd(10, 18), "Interés préstamo otorgado"))

    def loan_collect():
        d = ymd(11, 10)
        desc = "Cobro préstamo: Préstamo a Carlos (hermano)"
        t = D.tx("INCOME", pesos(400_000), d, banco, None, desc)
        debt_tx(loan_given, "COLLECTION", pesos(400_000), d, desc, banco, t)
    at(ymd(11, 10), loan_collect)

    # Loan received (RegisterLoanReceivedUseCase / RegisterSimpleDebtPaymentUseCase / RegisterSimpleDebtInterestUseCase)
    debt = D.ins("simple_debts", userId=D.uid, name="Préstamo de Andrés Gómez",
                 description="Préstamo para cuota inicial del portátil", createdAt=millis(ymd(9, 3)),
                 isActive=1, kind="RECEIVED")

    def debt_in():
        d = ymd(9, 3)
        desc = "Préstamo recibido: Préstamo de Andrés Gómez"
        t = D.tx("INCOME", pesos(2_000_000), d, banco, None, desc)
        debt_tx(debt, "LOAN_RECEIVED", pesos(2_000_000), d, desc, banco, t)
    at(ymd(9, 3), debt_in)

    def debt_pay(d, amount):
        desc = "Pago préstamo: Préstamo de Andrés Gómez"
        t = D.tx("EXPENSE", pesos(amount), d, banco, None, desc)
        debt_tx(debt, "PAYMENT", pesos(amount), d, desc, banco, t)

    def debt_interest(d, amount):
        # Interest: EXPENSE without deposit account, categorised in "Pago de Intereses"
        desc = "Interés préstamo"
        t = D.tx("EXPENSE", pesos(amount), d, None, intereses, desc)
        debt_tx(debt, "INTEREST", pesos(amount), d, desc, None, t)

    at(ymd(10, 15), lambda: debt_pay(ymd(10, 15), 600_000))
    at(ymd(10, 15), lambda: debt_interest(ymd(10, 15), 40_000))
    at(ymd(11, 15), lambda: debt_pay(ymd(11, 15), 600_000))
    at(ymd(11, 15), lambda: debt_interest(ymd(11, 15), 30_000))

    # --- credit card ---
    cc_rate, cut_day, due_day, min_pct, fee = 27.8, 20, 5, 5.0, pesos(24_900)
    tem = (1 + cc_rate / 100) ** (1 / 12) - 1
    card = D.ins("credit_cards", userId=D.uid, name="Visa Bancolombia", lastFourDigits="4821",
                 creditLimit=pesos(8_000_000), interestRateAnnual=cc_rate, cutOffDay=cut_day,
                 paymentDueDay=due_day, minPaymentType="PERCENTAGE", minPaymentPercent=min_pct,
                 minPaymentFixed=0, monthlyFee=fee, createdAt=millis(ymd(8, 25)), isActive=1)
    cc = {"debt": 0, "cycle_purchases": 0, "cycle_payments": 0, "prev_total": 0}

    def cc_tx(typ, amount, d, desc, dest_id=None, linked=None, installments=1, extract_id=None, hour=12):
        D.ins("credit_card_transactions", creditCardId=card, userId=D.uid, type=typ, amount=amount,
              description=desc, date=millis(d, hour), destinationAccountId=dest_id,
              linkedTransactionId=linked, installments=installments, extractId=extract_id)
        cc["debt"] += -amount if typ == "PAYMENT" else amount

    def purchase(d, dest_id, desc, amount, installments=1):
        # RegisterPurchaseUseCase: EXPENSE tx without deposit account + linked card PURCHASE
        t = D.tx("EXPENSE", pesos(amount), d, None, dest_id, desc)
        cc_tx("PURCHASE", pesos(amount), d, desc, dest_id, t, installments)
        cc["cycle_purchases"] += pesos(amount)

    def pay_card(d, amount_centavos):
        # RegisterPaymentUseCase: EXPENSE from deposit + linked card PAYMENT
        desc = "Pago TC: Visa Bancolombia"
        t = D.tx("EXPENSE", amount_centavos, d, banco, None, desc)
        cc_tx("PAYMENT", amount_centavos, d, desc, None, t)
        cc["cycle_payments"] += amount_centavos

    def register_extract(d):
        # RegisterExtractUseCase: extract row, then interest/fee rows linked via extractId
        remaining = max(cc["prev_total"] - cc["cycle_payments"], 0)
        interest = int(round(remaining * tem / 100)) * 100  # TEA -> TEM on unpaid balance
        billing = cc["cycle_purchases"]
        paid = cc["cycle_payments"]
        total = cc["debt"] + interest + fee
        ex_id = D.ins("credit_card_extracts", creditCardId=card, cutOffDate=millis(d), billingAmount=billing,
                      currentInterest=interest, lateInterest=0, otherCharges=fee, paymentsAndCredits=paid,
                      totalBankBalance=total, minimumPayment=int(round(total * min_pct / 100 / 100)) * 100,
                      uncollectedInterest=0, isReconciled=1, registeredAt=millis(d, 14))
        if interest > 0:
            t = D.tx("EXPENSE", interest, d, None, intereses, "Interés corriente (extracto)")
            cc_tx("INTEREST", interest, d, "Interés corriente (extracto)", intereses, t, 1, ex_id)
        t = D.tx("EXPENSE", fee, d, None, intereses, "Otros cargos (extracto)")
        cc_tx("FEE", fee, d, "Otros cargos (extracto)", intereses, t, 1, ex_id)
        assert cc["debt"] == total
        cc.update(cycle_purchases=0, cycle_payments=0, prev_total=total)

    buys = [
        (ymd(9, 4), mercado, "Éxito Calle 80: mercado", 285_400, 1),
        (ymd(9, 9), ropa, "Tenis Adidas (Falabella)", 389_900, 3),
        (ymd(9, 14), juegos, "Cine Colombia: entradas y combo", 62_000, 1),
        (ymd(9, 17), restaurantes, "Crepes & Waffles", 94_500, 1),
        (ymd(9, 25), transporte, "Gasolina Terpel", 120_000, 1),
        (ymd(9, 29), salud, "Droguería Cruz Verde", 78_300, 1),
        (ymd(10, 3), mercado, "Jumbo: mercado del mes", 342_800, 1),
        (ymd(10, 11), juegos, "Steam: videojuego", 129_900, 1),
        (ymd(10, 16), restaurantes, "Andrés Carne de Res", 218_000, 1),
        (ymd(10, 19), transporte, "Gasolina Terpel", 115_000, 1),
        (ymd(10, 24), salud, "Consulta odontología", 160_000, 1),
        (ymd(10, 28), mercado, "Éxito: mercado", 276_100, 1),
        (ymd(11, 4), ropa, "Chaqueta Arturo Calle", 259_900, 1),
        (ymd(11, 9), juegos, "Concierto: boletas Tuboleta", 340_000, 1),
        (ymd(11, 14), transporte, "Gasolina Terpel", 118_000, 1),
        (ymd(11, 18), restaurantes, "Wok: cena con amigos", 87_000, 1),
        (ymd(11, 23), mercado, "Jumbo: mercado", 311_400, 1),
        (ymd(12, 2), necesidades, "Homecenter: artículos del hogar", 189_900, 1),
        (ymd(12, 4), restaurantes, "Pizzería Il Forno", 76_500, 1),
        (ymd(12, 6), transporte, "Gasolina Terpel", 120_000, 1),
    ]
    for d, dest_id, desc, amount, inst in buys:
        at(d, lambda d=d, dest_id=dest_id, desc=desc, amount=amount, inst=inst: purchase(d, dest_id, desc, amount, inst))
    for m in (9, 10, 11):
        at(ymd(m, cut_day), lambda m=m: register_extract(ymd(m, cut_day)))
    at(ymd(10, 5), lambda: pay_card(ymd(10, 5), cc["prev_total"]))                        # full payment
    at(ymd(11, 5), lambda: pay_card(ymd(11, 5), int(cc["prev_total"] * 0.4 // 100) * 100))  # partial -> interest next cut
    at(ymd(12, 5), lambda: pay_card(ymd(12, 5), cc["prev_total"]))                        # pays Nov statement in full

    # --- random everyday expenses, per deposit account ---
    # (category, descriptions, min pesos, max pesos)
    daily = {
        efectivo: (0.55, [
            (transporte, ["Pasaje bus", "Recarga Tullave", "Taxi corto"], 4_000, 20_000),
            (mercado, ["Plaza de mercado: frutas y verduras", "Tienda de barrio"], 18_000, 55_000),
            (restaurantes, ["Almuerzo corrientazo", "Tinto y empanada", "Almuerzo en el trabajo"], 8_000, 24_000),
        ]),
        nequi: (0.55, [
            (restaurantes, ["Rappi: domicilio", "Domicilio almuerzo", "Café con amigos"], 18_000, 62_000),
            (transporte, ["Uber", "InDrive", "Uber al aeropuerto"], 9_000, 32_000),
            (juegos, ["Cerveza con amigos", "Billar y cervezas"], 25_000, 70_000),
            (necesidades, ["Tienda D1: aseo", "Droguería: vitaminas"], 15_000, 60_000),
        ]),
    }
    banco_random = [
        (0.14, mercado, ["Éxito: compra semanal", "Jumbo: compra semanal", "Ara: compra de la semana"], 110_000, 240_000),
        (0.045, salud, ["Droguería Cruz Verde", "Copago EPS", "Consulta médica"], 18_000, 85_000),
    ]

    d = START
    while d <= END:
        for fn in sched.get(d, []):
            fn()
        for acct, (prob, options) in daily.items():
            if rng.random() < prob:
                cat, descs, lo, hi = rng.choice(options)
                amt = pesos(round(rng.randint(lo, hi) / 500) * 500)
                if D.can_afford(acct, amt):
                    D.tx("EXPENSE", amt, d, acct, cat, rng.choice(descs))
        if d.day > 6:  # keep the first days of the month clear for bills/transfers
            for prob, cat, descs, lo, hi in banco_random:
                if rng.random() < prob:
                    amt = pesos(round(rng.randint(lo, hi) / 500) * 500)
                    if D.balance[banco] - amt > pesos(300_000):
                        D.tx("EXPENSE", amt, d, banco, cat, rng.choice(descs))
        d += timedelta(days=1)

    con.commit()
    con.execute("PRAGMA journal_mode = DELETE")
    con.execute("VACUUM")
    con.close()
    return D.balance


def norm(sql):
    s = re.sub(r"IF NOT EXISTS\s+", "", sql or "", flags=re.I).replace("`", "")
    return re.sub(r"\s+", " ", s).strip().replace('"', "")


def verify(path):
    db = json.loads(SCHEMA.read_text(encoding="utf-8"))["database"]
    con = sqlite3.connect(path)
    print("integrity_check:", con.execute("PRAGMA integrity_check").fetchone()[0])
    print("foreign_key_check rows:", len(con.execute("PRAGMA foreign_key_check").fetchall()))
    print("user_version:", con.execute("PRAGMA user_version").fetchone()[0])
    print("journal_mode:", con.execute("PRAGMA journal_mode").fetchone()[0])
    print("identity:", con.execute("SELECT id, identity_hash FROM room_master_table").fetchall(),
          "expected", db["identityHash"])
    expected = {}
    for ent in db["entities"]:
        t = ent["tableName"]
        expected[t] = norm(ent["createSql"].replace("${TABLE_NAME}", t))
        for idx in ent.get("indices", []):
            expected[idx["name"]] = norm(idx["createSql"].replace("${TABLE_NAME}", t))
    actual = {n: norm(s) for n, s in con.execute(
        "SELECT name, sql FROM sqlite_master WHERE type IN ('table','index') AND sql IS NOT NULL "
        "AND name NOT LIKE 'sqlite_%' AND name != 'room_master_table'")}
    print("schema match:", expected == actual)
    for (t,) in con.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name"):
        print(f"  {t}: {con.execute(f'SELECT COUNT(*) FROM {t}').fetchone()[0]}")
    print("deposit balances (DAO formula, COP):")
    for i, name, bal in con.execute(
            "SELECT da.id, da.name, COALESCE(SUM(CASE WHEN t.type='INCOME' THEN t.amount ELSE 0 END),0)"
            " - COALESCE(SUM(CASE WHEN t.type='EXPENSE' THEN t.amount ELSE 0 END),0)"
            " FROM deposit_accounts da LEFT JOIN transactions t ON t.depositAccountId = da.id GROUP BY da.id"):
        print(f"  {name}: {bal / 100:,.0f}")
    # Running balance must never dip below zero (ordered by date, then id)
    run = {}
    worst = None
    for acct, typ, amt, dt in con.execute(
            "SELECT depositAccountId, type, amount, date FROM transactions "
            "WHERE depositAccountId IS NOT NULL ORDER BY date, id"):
        run[acct] = run.get(acct, 0) + (amt if typ == "INCOME" else -amt)
        worst = run[acct] if worst is None else min(worst, run[acct])
    print("min running balance (COP):", f"{worst / 100:,.0f}")
    for q, label in [
        ("SELECT name, (SELECT COALESCE(SUM(CASE WHEN type IN ('LOAN_RECEIVED','LOAN_GIVEN','INTEREST') THEN amount ELSE 0 END)"
         " - SUM(CASE WHEN type IN ('PAYMENT','COLLECTION') THEN amount ELSE 0 END),0) FROM simple_debt_transactions WHERE debtId=d.id) FROM simple_debts d", "debt balances"),
        ("SELECT name, (SELECT COALESCE(SUM(CASE WHEN type IN ('PURCHASE','INTEREST','FEE') THEN amount ELSE 0 END)"
         " - SUM(CASE WHEN type='PAYMENT' THEN amount ELSE 0 END),0) FROM credit_card_transactions WHERE creditCardId=c.id) FROM credit_cards c", "card debt"),
    ]:
        print(label + ":", [(n, f"{v / 100:,.0f}") for n, v in con.execute(q)])
    print("CDT balance:", con.execute(
        "SELECT (SELECT COALESCE(SUM(amount),0) FROM savings_movements) + (SELECT COALESCE(SUM(amount),0) FROM transactions "
        "WHERE destinationAccountId = (SELECT id FROM destination_accounts WHERE name='CDT Bancolombia') AND type='EXPENSE')").fetchone()[0] / 100)
    print("Fondo balance:", con.execute(
        "SELECT (SELECT COALESCE(SUM(amount),0) FROM investment_fluctuations) + (SELECT COALESCE(SUM(amount),0) FROM transactions "
        "WHERE destinationAccountId = (SELECT id FROM destination_accounts WHERE name='Fondo Fiducuenta') AND type='EXPENSE')").fetchone()[0] / 100)
    con.close()


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--out", required=True, help="output .db path")
    ap.add_argument("--no-verify", action="store_true")
    args = ap.parse_args()
    generate(args.out)
    print("written:", args.out)
    if not args.no_verify:
        verify(args.out)


if __name__ == "__main__":
    main()
