import { useId, useState, type FormEvent } from 'react';
import { useNavigate } from 'react-router';
import { signupSession } from '../lib/signupSession';
import { LANDING_TEXTS } from '../lib/landingTexts';
import s from './baseDomain.module.css';
import f from './StartForm.module.css';

const LOOKS_LIKE_EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

type StartFormProps = {
  /** A line under the field. */
  hint: string;
  /** The closing band draws the form on the navy ground. */
  inverse?: boolean;
};

/**
 * "Work email" + "Create your workspace" on the landing page (AC-012.1–AC-012.3): checks the format only, keeps
 * the address for the email step and opens `/signup`; the free-mail refusal stays with that step (AC-001.4).
 */
export function StartForm({ hint, inverse = false }: StartFormProps) {
  const id = useId();
  const navigate = useNavigate();
  const [value, setValue] = useState('');
  const [error, setError] = useState<string | null>(null);

  function start(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const email = value.trim().toLowerCase();
    if (!LOOKS_LIKE_EMAIL.test(email)) {
      setError(LANDING_TEXTS.invalidEmail);
      return;
    }
    signupSession.setEmail(email);
    // Navigate once the submit event is over: inside it, the router's transition makes React treat the form as
    // an action form and build its FormData.
    queueMicrotask(() => void navigate('/signup'));
  }

  return (
    <form className={inverse ? `${f.form} ${f.inverse}` : f.form} onSubmit={start} noValidate>
      <label className={s.label} htmlFor={`${id}-email`}>
        Work email
      </label>
      <div className={f.row}>
        <input
          className={s.input}
          id={`${id}-email`}
          name="email"
          type="email"
          inputMode="email"
          autoComplete="email"
          placeholder="name@company.com"
          value={value}
          aria-invalid={error ? true : undefined}
          aria-describedby={`${id}-help`}
          onChange={(event) => {
            setValue(event.target.value);
            setError(null);
          }}
        />
        <button className={s.btn} type="submit">
          Create your workspace
        </button>
      </div>
      <p id={`${id}-help`} className={error ? s.err : s.hint} role={error ? 'alert' : undefined}>
        {error ?? hint}
      </p>
    </form>
  );
}
