import {ChangeDetectionStrategy, Component, forwardRef, input, numberAttribute, signal} from '@angular/core';
import {ControlValueAccessor, NG_VALUE_ACCESSOR} from '@angular/forms';
import {TranslatePipe} from '@core/services/i18n/translate.pipe';
import {ButtonComponent} from '../button/button.component';

let uid = 0;

@Component({
  selector: 'app-number-stepper',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ButtonComponent, TranslatePipe],
  providers: [{provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => NumberStepperComponent), multi: true}],
  template: `
    @if (label()) {
      <label class="ns__label" [attr.for]="id">{{ label() }}</label>
    }
    <div class="ns__box" role="group" [class.ns__box--disabled]="disabled()">
      <app-button variant="ghost" size="sm" icon="minus" iconOnly [disabled]="disabled() || value() <= min()"
                  [attr.aria-label]="'common.decrease' | t" (click)="step(-1)"/>
      <input [id]="id" class="ns__input" type="number" inputmode="numeric" [min]="min()" [max]="max()"
             [value]="value()" [disabled]="disabled()" (change)="onTyped($any($event.target))" (blur)="touched()"/>
      <app-button variant="ghost" size="sm" icon="plus" iconOnly [disabled]="disabled() || value() >= max()"
                  [attr.aria-label]="'common.increase' | t" (click)="step(1)"/>
    </div>
  `,
  styles: [
    `      :host {
        display: block;
      }

      .ns__label {
        display: block;
        margin-bottom: 6px;
        font-size: var(--type-caption-size);
        font-weight: 600;
        color: var(--text);
      }

      .ns__box {
        display: inline-flex;
        align-items: center;
        gap: 2px;
        height: 44px;
        padding-inline: 6px;
        border-radius: var(--radius-pill);
        background: var(--surface);
        box-shadow: inset 0 0 0 1px var(--border);
        transition: box-shadow var(--duration-fast) var(--ease-standard);

        &:focus-within {
          box-shadow: inset 0 0 0 1.5px var(--accent-focus, var(--accent));
        }
      }

      .ns__box--disabled {
        opacity: 0.55;
      }

      .ns__input {
        width: 48px;
        border: none;
        outline: none;
        background: none;
        font-family: var(--font-text);
        font-size: var(--type-body-size);
        font-weight: 600;
        font-variant-numeric: tabular-nums;
        text-align: center;
        color: var(--text);
        appearance: textfield;
        -moz-appearance: textfield;

        &::-webkit-outer-spin-button,
        &::-webkit-inner-spin-button {
          margin: 0;
          -webkit-appearance: none;
        }
      }
    `,
  ],
})
export class NumberStepperComponent implements ControlValueAccessor {
  readonly label = input('');
  readonly min = input(0, {transform: numberAttribute});
  readonly max = input(100, {transform: numberAttribute});

  readonly id = `ns-${uid++}`;
  protected readonly value = signal(0);
  protected readonly disabled = signal(false);

  private onChange: (value: number) => void = () => undefined;
  private onTouched: () => void = () => undefined;

  writeValue(value: number | string | null): void {
    const parsed = Number(value);
    this.value.set(Number.isFinite(parsed) ? parsed : this.min());
  }

  registerOnChange(fn: (value: number) => void): void {
    this.onChange = fn;
  }

  registerOnTouched(fn: () => void): void {
    this.onTouched = fn;
  }

  setDisabledState(disabled: boolean): void {
    this.disabled.set(disabled);
  }

  step(delta: number): void {
    this.set(this.value() + delta);
  }

  onTyped(target: HTMLInputElement): void {
    this.set(Math.round(Number(target.value)));
    target.value = String(this.value());
  }

  touched(): void {
    this.onTouched();
  }

  private set(next: number): void {
    const clamped = Math.min(this.max(), Math.max(this.min(), Number.isFinite(next) ? next : this.min()));
    this.value.set(clamped);
    this.onChange(clamped);
  }
}
