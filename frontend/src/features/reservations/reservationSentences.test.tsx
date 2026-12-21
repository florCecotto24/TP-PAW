import { cleanup, render } from '@testing-library/react';
import { Trans } from 'react-i18next';
import { afterEach, describe, expect, it } from 'vitest';
import i18n from '../../i18n';

describe('reservation sentences', () => {
  afterEach(async () => {
    cleanup();
    await i18n.changeLanguage('es');
  });

  it.each([
    ['es', 'El dueño de Fiat Cronos se pondrá en contacto con vos a rider@test.com para coordinar la entrega del vehículo.'],
    ['en', 'The owner of Fiat Cronos will contact you at rider@test.com to arrange the vehicle hand-over.'],
  ])('testTheContactSentenceIsWholeIn%s', async (language, expected) => {
    // 1.Arrange
    await i18n.changeLanguage(language);

    // 2.Act
    const { container } = render(
      <Trans
        i18nKey="res.confirmation.contact"
        values={{ car: 'Fiat Cronos', email: 'rider@test.com' }}
        components={{ strong: <strong /> }}
      />,
    );

    // 3.Assert
    expect(container.textContent).toBe(expected);
  });

  it('testTheCarOfTheNewReservationSentenceIsBold', () => {
    // 1.Arrange
    const sentence = (
      <Trans i18nKey="res.new.description" values={{ car: 'Fiat Cronos' }} components={{ strong: <strong /> }} />
    );

    // 2.Act
    const { container } = render(sentence);

    // 3.Assert
    expect(container.querySelector('strong')?.textContent).toBe('Fiat Cronos');
  });
});
