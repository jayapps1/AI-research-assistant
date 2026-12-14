import { useId, useState, type ReactNode } from "react";
import { NavLink } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Badge, Button, Card, Modal, Pagination } from "../../components/ui";
import type { PageResponse } from "../../types/api";
import { commercialApi, type AdminRow, type Filters } from "./api";
import { text, human, rows, inputDate, utc, adminBillingLinks } from "./presentation";
import "./adminBilling.css";

export function AdminBillingNav() {
  const config = useQuery({
    queryKey: ["admin", "billing", "configuration"],
    queryFn: commercialApi.configuration,
  });
  return (
    <div className="commercial-nav">
      <div className="commercial-heading">
        <h2>Billing & Revenue</h2>
        {config.data && (
          <Badge tone={config.data.environment === "TEST" ? "warning" : "info"}>
            PAYSTACK {config.data.environment} ENVIRONMENT
          </Badge>
        )}
      </div>
      {config.data?.environment === "TEST" && (
        <p>
          No real charges are being processed. TEST volume is not real business
          revenue.
        </p>
      )}
      <nav aria-label="Billing and Revenue">
        {adminBillingLinks.map(([label, to]) => (
          <NavLink key={to} to={to} end>
            {label}
          </NavLink>
        ))}
      </nav>
    </div>
  );
}

export function LoadState({
  loading,
  error,
  empty,
  children,
}: {
  loading?: boolean;
  error?: boolean;
  empty?: boolean;
  children: ReactNode;
}) {
  return loading ? (
    <Card>
      <p role="status">Loading billing information…</p>
    </Card>
  ) : error ? (
    <Card>
      <p role="alert">
        Unable to load billing information. Refresh or try again later.
      </p>
    </Card>
  ) : empty ? (
    <Card>
      <p>No matching records.</p>
    </Card>
  ) : (
    <>{children}</>
  );
}

export function ReportFilters({
  value,
  onChange,
  search = false,
  statuses,
  environment = false,
  purchaseType = false,
  dates = false,
}: {
  value: Filters;
  onChange: (value: Filters) => void;
  search?: boolean;
  statuses?: readonly string[];
  environment?: boolean;
  purchaseType?: boolean;
  dates?: boolean;
}) {
  const set = (key: string, next: string) =>
    onChange({ ...value, [key]: next, page: 0 });
  return (
    <div className="commercial-filters">
      {search && (
        <label>
          Search
          <input
            className="input"
            value={value.search ?? ""}
            onChange={(e) => set("search", e.target.value)}
            placeholder="Workspace, customer or email"
          />
        </label>
      )}
      {statuses && (
        <label>
          Status or access filter
          <select
            className="select"
            value={value.filter ?? value.status ?? ""}
            onChange={(e) =>
              set("filter" in value ? "filter" : "status", e.target.value)
            }
          >
            <option value="">All</option>
            {statuses.map((s) => (
              <option key={s} value={s}>
                {human(s)}
              </option>
            ))}
          </select>
        </label>
      )}
      {environment && (
        <label>
          Payment environment
          <select
            className="select"
            value={value.environment ?? ""}
            onChange={(e) => set("environment", e.target.value)}
          >
            <option value="">Both, reported separately</option>
            <option value="TEST">TEST</option>
            <option value="LIVE">LIVE</option>
          </select>
        </label>
      )}
      {purchaseType && (
        <label>
          Purchase type
          <select
            className="select"
            value={value.purchaseType ?? ""}
            onChange={(e) => set("purchaseType", e.target.value)}
          >
            <option value="">All purchases</option>
            <option value="SUBSCRIPTION">Subscription</option>
            <option value="AI_CREDIT_PACK">AI Credit Pack</option>
          </select>
        </label>
      )}
      {dates && (
        <>
          <label>
            Reporting period
            <select
              className="select"
              value={value.period ?? "LAST_30_DAYS"}
              onChange={(e) => set("period", e.target.value)}
            >
              {[
                "TODAY",
                "LAST_7_DAYS",
                "LAST_30_DAYS",
                "THIS_MONTH",
                "PREVIOUS_MONTH",
                "CUSTOM",
              ].map((p) => (
                <option key={p} value={p}>
                  {human(p)}
                </option>
              ))}
            </select>
          </label>
          {value.period === "CUSTOM" && (
            <>
              <label>
                From (UTC)
                <input
                  aria-label="From UTC"
                  className="input"
                  type="datetime-local"
                  value={inputDate(value.from)}
                  onChange={(e) => set("from", utc(e.target.value) ?? "")}
                />
              </label>
              <label>
                Until, exclusive (UTC)
                <input
                  aria-label="Until UTC"
                  className="input"
                  type="datetime-local"
                  value={inputDate(value.to)}
                  onChange={(e) => set("to", utc(e.target.value) ?? "")}
                />
              </label>
            </>
          )}
        </>
      )}
    </div>
  );
}

export interface Column {
  key: string;
  label: string;
  render?: (row: AdminRow) => ReactNode;
}
export function AdminTable({
  data,
  columns,
  label,
  actions,
}: {
  data: AdminRow[];
  columns: Column[];
  label: string;
  actions?: (row: AdminRow) => ReactNode;
}) {
  return !data.length ? (
    <p>No matching records.</p>
  ) : (
    <div
      className="commercial-table"
      role="region"
      aria-label={label}
      tabIndex={0}
    >
      <table>
        <caption className="sr-only">{label}</caption>
        <thead>
          <tr>
            {columns.map((c) => (
              <th key={c.key} scope="col">
                {c.label}
              </th>
            ))}
            {actions && <th scope="col">Actions</th>}
          </tr>
        </thead>
        <tbody>
          {data.map((r, i) => (
            <tr key={text(r.id ?? r.workspaceId ?? i)}>
              {columns.map((c) => (
                <td key={c.key}>{c.render ? c.render(r) : text(r[c.key])}</td>
              ))}
              {actions && (
                <td>
                  <div className="commercial-actions">{actions(r)}</div>
                </td>
              )}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
export function PageControls({
  data,
  onPage,
}: {
  data?: PageResponse<AdminRow>;
  onPage: (page: number) => void;
}) {
  return data && data.totalPages > 1 ? (
    <Pagination
      page={data.number ?? data.page ?? 0}
      totalPages={data.totalPages}
      onPageChange={onPage}
    />
  ) : null;
}
export function Facts({
  data,
  fields,
}: {
  data: AdminRow;
  fields: readonly string[];
}) {
  return (
    <dl className="commercial-facts">
      {fields.map((key) => (
        <div key={key}>
          <dt>{human(key)}</dt>
          <dd>{text(data[key])}</dd>
        </div>
      ))}
    </dl>
  );
}
export function SectionRows({
  title,
  data,
  fields,
}: {
  title: string;
  data: unknown;
  fields: string[];
}) {
  return (
    <section>
      <h3>{title}</h3>
      <AdminTable
        data={rows(data)}
        label={title}
        columns={fields.map((key) => ({ key, label: human(key) }))}
      />
    </section>
  );
}

export interface FormField {
  key: string;
  label: string;
  type?: string;
  required?: boolean;
  options?: readonly (readonly [string, string])[];
  help?: string;
}
export function BusinessFormDialog({
  title,
  fields,
  initial,
  onClose,
  onSubmit,
  pending,
  error,
  children,
}: {
  title: string;
  fields: FormField[];
  initial?: Record<string, string>;
  onClose: () => void;
  onSubmit: (values: Record<string, string>) => void;
  pending?: boolean;
  error?: boolean;
  children?: ReactNode;
}) {
  const [values, setValues] = useState(initial ?? {});
  const formId = useId();
  return (
    <Modal
      title={title}
      open
      onClose={() => !pending && onClose()}
      closeDisabled={pending}
      className="commercial-modal"
    >
      <form
        onSubmit={(e) => {
          e.preventDefault();
          onSubmit(values);
        }}
      >
        <div className="commercial-form">
          {fields.map((f) => (
            <div className="commercial-field" key={f.key}>
              <label htmlFor={`${formId}-${f.key}`}>
                {f.label}
                {f.required ? " *" : ""}
              </label>
              {f.options ? (
                <select
                  id={`${formId}-${f.key}`}
                  className="select"
                  multiple={f.type === "multiselect"}
                  required={f.required}
                  value={
                    f.type === "multiselect"
                      ? (values[f.key] ?? "").split(",").filter(Boolean)
                      : (values[f.key] ?? "")
                  }
                  onChange={(e) =>
                    setValues({
                      ...values,
                      [f.key]:
                        f.type === "multiselect"
                          ? Array.from(
                              e.target.selectedOptions,
                              (o) => o.value,
                            ).join(",")
                          : e.target.value,
                    })
                  }
                >
                  {f.type !== "multiselect" && (
                    <option value="">
                      {f.required ? "Select…" : "Not specified"}
                    </option>
                  )}
                  {f.options.map(([key, label]) => (
                    <option key={key} value={key}>
                      {label}
                    </option>
                  ))}
                </select>
              ) : f.type === "textarea" ? (
                <textarea
                  id={`${formId}-${f.key}`}
                  className="textarea"
                  maxLength={1000}
                  required={f.required}
                  value={values[f.key] ?? ""}
                  onChange={(e) =>
                    setValues({ ...values, [f.key]: e.target.value })
                  }
                />
              ) : (
                <input
                  id={`${formId}-${f.key}`}
                  className="input"
                  type={f.type ?? "text"}
                  step={f.type === "number" ? "any" : undefined}
                  required={f.required}
                  value={values[f.key] ?? ""}
                  onChange={(e) =>
                    setValues({ ...values, [f.key]: e.target.value })
                  }
                />
              )}
              {f.help && <small>{f.help}</small>}
            </div>
          ))}
        </div>
        {children}
        {error && (
          <p role="alert">
            Unable to complete this action. Check the fields and try again.
          </p>
        )}
        <div className="commercial-actions">
          <Button
            type="button"
            variant="secondary"
            disabled={pending}
            onClick={onClose}
          >
            Cancel
          </Button>
          <Button type="submit" disabled={pending}>
            {pending ? "Saving…" : "Confirm"}
          </Button>
        </div>
      </form>
    </Modal>
  );
}
