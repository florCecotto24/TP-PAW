import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';
import i18n from '../../../i18n';
import FileInputField from './FileInputField';

function Harness({ multiple }: { multiple?: boolean }) {
  const [names, setNames] = useState<string[]>([]);
  return (
    <FileInputField
      id="docs"
      multiple={multiple}
      fileNames={names}
      onFiles={(files) => setNames(files.map((f) => f.name))}
    />
  );
}

function pick(input: HTMLElement, ...names: string[]) {
  const files = names.map((name) => new File(['x'], name, { type: 'application/pdf' }));
  fireEvent.change(input, { target: { files } });
}

describe('FileInputField', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(async () => {
    cleanup();
    await i18n.changeLanguage('es');
  });

  it('testShowsPromptInAppLanguageBeforeChoosing', async () => {
    // 1.Arrange
    await i18n.changeLanguage('en');

    // 2.Act
    render(<Harness />);

    // 3.Assert
    expect(screen.getByText('Choose file…')).toBeInTheDocument();
  });

  it('testPromptFollowsMultipleInSpanish', () => {
    // 1.Arrange / 2.Act
    render(<Harness multiple />);

    // 3.Assert
    expect(screen.getByText('Elegir archivos…')).toBeInTheDocument();
  });

  it('testChoosingFileShowsItsNameAsTheFieldName', () => {
    // 1.Arrange
    render(<Harness />);

    // 2.Act
    pick(screen.getByLabelText('Elegir archivo…'), 'seguro.pdf');

    // 3.Assert
    expect(screen.getByLabelText('seguro.pdf')).toHaveAttribute('type', 'file');
  });

  it('testChoosingSeveralFilesListsAllNames', () => {
    // 1.Arrange
    render(<Harness multiple />);

    // 2.Act
    pick(screen.getByLabelText('Elegir archivos…'), 'a.png', 'b.png');

    // 3.Assert
    expect(screen.getByText('a.png, b.png')).toBeInTheDocument();
  });

  it('testErrorIsLinkedToTheInput', () => {
    // 1.Arrange / 2.Act
    render(<FileInputField id="docs" error="Archivo muy grande" onFiles={() => {}} />);

    // 3.Assert
    expect(screen.getByLabelText('Elegir archivo…')).toHaveAttribute('aria-describedby', 'docs-error');
  });
});
